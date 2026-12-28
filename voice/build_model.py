#!/usr/bin/env python3
"""Turns the general Arabic Vosk model into a small one that only knows voice/commands.txt.

  build_model.py <unpacked vosk-model-ar-mgb2-0.4> <output folder>

Needs numpy and the Kaldi and OpenFst command-line tools on PATH (conda-forge: kaldi, openfst).
The acoustic model is kept, stored in 8 bits; its 419 MB dictionary graph is replaced.
"""
import hashlib
import itertools
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np

# How the model spells sounds (Buckwalter letters).
LETTERS = dict(zip("ءآأؤإئابةتثجحخدذرزسشصضطظعغفقكلمنهوىي", "'|>&<}AbptvjHxdVrzs$SDTZEgfqklmnhwYy"))
UNKNOWN = "[unk]"
UNKNOWN_COST = 5.0  # per sound; lower rejects more speech, commands included


def phrases(path):
    """{spoken phrase: button label}"""
    found = {}
    for line in path.read_text("utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        label, pattern = (part.strip() for part in line.split("=", 1))
        parts = [part[1:-1].split("|") if part[0] == "(" else [part] for part in re.findall(r"\([^)]*\)|\S+", pattern)]
        for words in itertools.product(*parts):
            phrase = " ".join(" ".join(words).split())
            if found.setdefault(phrase, label) != label:
                sys.exit(f"'{phrase}' means both '{found[phrase]}' and '{label}'")
    return found


def run(command, **kw):
    return subprocess.run(["bash", "-o", "pipefail", "-c", command], check=True, stdout=subprocess.PIPE, **kw).stdout


def build_graph(model, out, commands, tmp):
    phones = dict(line.split() for line in (model / "graph/phones.txt").read_text().splitlines())
    phones = {name: int(number) for name, number in phones.items() if name[0] != "#"}
    known = {name[:-2] for name in phones if name[-2:] == "_B"}
    words = {UNKNOWN: 1}
    arcs, final, states = [], [], itertools.count(1)
    first_extra = max(phones.values()) + 1  # one end marker per phrase keeps the graph determinizable
    silence = phones["SIL"]

    def arc(a, b, phone=0, word=0, cost=0.0):
        arcs.append(f"{a} {b} {phone} {word} {cost}")

    start = next(states)
    arc(0, start)
    arc(0, start, silence, 0, 0.7)
    end_marker = first_extra
    for phrase in sorted(commands):
        here = start
        for word in phrase.split():
            sounds = [LETTERS[letter] for letter in word]
            assert len(sounds) > 1 and set(sounds) <= known, word
            for i, sound in enumerate(sounds):
                place = "B" if i == 0 else "E" if i == len(sounds) - 1 else "I"
                there = next(states)
                arc(here, there, phones[f"{sound}_{place}"], words.setdefault(word, len(words) + 1) if i == 0 else 0)
                here = there
            there = next(states)
            arc(here, there, 0, 0, 0.7)
            arc(here, there, silence, 0, 0.7)
            here = there
        there = next(states)
        arc(here, there, end_marker)
        end_marker += 1
        final.append(there)

    # Anything else: a free run of sounds that comes out as [unk].
    loop, last, done = next(states), next(states), next(states)
    for sound in sorted(known - {"SIL"}):
        arc(start, loop, phones[sound + "_B"], words[UNKNOWN], UNKNOWN_COST)
        arc(loop, loop, phones[sound + "_I"], 0, UNKNOWN_COST)
        arc(loop, last, phones[sound + "_E"], 0, UNKNOWN_COST)
    between = next(states)
    arc(last, between)
    arc(last, between, silence, 0, 0.7)
    arc(between, start)
    arc(between, done, end_marker)
    final.append(done)
    # Silence alone is a valid (empty) result.
    quiet = next(states)
    arc(start, quiet, end_marker + 1, 0, 1.0)
    final.append(quiet)

    (tmp / "lg.txt").write_text("\n".join(arcs + [str(state) for state in final]) + "\n")
    (tmp / "extra.int").write_text("\n".join(map(str, range(first_extra, end_marker + 2))) + "\n")
    mdl, tree = model / "am/final.mdl", model / "am/tree"
    info = dict(line.split() for line in run(f"tree-info {tree}").decode().splitlines())
    context = f"--context-size={info['context-width']} --central-position={info['central-position']}"
    run(f"""cd {tmp}
        fstcompile lg.txt | fstdeterminizestar --use-log=true | fstminimizeencoded | fstpushspecial | fstarcsort --sort_type=ilabel > LG.fst
        fstcomposecontext {context} --read-disambig-syms=extra.int --write-disambig-syms=clg.int ilabels LG.fst | fstarcsort --sort_type=ilabel > CLG.fst
        make-h-transducer --disambig-syms-out=tid.int --transition-scale=1.0 ilabels {tree} {mdl} > Ha.fst
        fsttablecompose Ha.fst CLG.fst | fstdeterminizestar --use-log=true | fstrmsymbols tid.int | fstrmepslocal | fstminimizeencoded > HCLGa.fst
        add-self-loops --self-loop-scale=1.0 --reorder=true {mdl} HCLGa.fst | fstconvert --fst_type=const > HCLG.fst""")
    graph = out / "graph"
    (graph / "phones").mkdir(parents=True)
    shutil.copy(tmp / "HCLG.fst", graph)
    (graph / "words.txt").write_text("<eps> 0\n" + "".join(f"{w} {n}\n" for w, n in words.items()), "utf-8")
    shutil.copy(model / "graph/phones/word_boundary.int", graph / "phones")


def compress(source, target):
    """Rewrites big float matrices in Kaldi's own 8-bit format, which it reads back transparently."""
    data = source.read_bytes()
    out, at = bytearray(), 0
    for match in re.finditer(rb"FM \x04(.{4})\x04(.{4})", data, re.S):
        rows, cols = (int.from_bytes(match[i], "little") for i in (1, 2))
        size = rows * cols * 4
        if match.start() < at or rows * cols < 20000 or match.end() + size > len(data):
            continue
        values = np.frombuffer(data, "<f4", rows * cols, match.end()).reshape(rows, cols)
        low, high = float(values.min()), float(values.max())
        span = high - low
        # Per column: minimum, two quartiles and maximum as 16 bits, then a byte per value (format "CM").
        ordered = np.sort(values, axis=0)
        q = rows // 4
        marks = np.clip(np.floor((ordered[[0, q, 3 * q, -1]] - low) / span * 65535 + 0.499), 0, 65535).astype(int)
        for i, top in ((0, 65532), (1, 65533), (2, 65534), (3, 65535)):
            marks[i] = np.minimum(np.maximum(marks[i], marks[i - 1] + 1 if i else 0), top)
        p = low + span * marks / 65535.0
        f = np.where(values < p[1], (values - p[0]) / (p[1] - p[0]) * 64,
                     np.where(values < p[2], 64 + (values - p[1]) / (p[2] - p[1]) * 128,
                              192 + (values - p[2]) / (p[3] - p[2]) * 63))
        packed = np.clip(np.floor(f + 0.5), 0, 255).astype(np.uint8)
        out += data[at:match.start()] + b"CM " + np.array([low, span], "<f4").tobytes()
        out += np.array([rows, cols], "<i4").tobytes() + marks.T.astype("<u2").tobytes() + packed.T.tobytes()
        at = match.end() + size
    target.write_bytes(out + data[at:])


def main():
    model, out = Path(sys.argv[1]).resolve(), Path(sys.argv[2]).resolve()
    here = Path(__file__).resolve().parent
    if out.exists():
        sys.exit(f"{out} already exists")
    commands = phrases(here / "commands.txt")
    for folder in ("conf", "ivector"):
        shutil.copytree(model / folder, out / folder)
    conf = out / "conf/model.conf"
    # The free run of sounds makes the default search settings far too slow.
    conf.write_text(conf.read_text().replace("--max-active=7000", "--max-active=2000")
                    .replace("--lattice-beam=6.0", "--lattice-beam=2.0"))
    (out / "am").mkdir()
    with tempfile.TemporaryDirectory() as tmp:
        build_graph(model, out, commands, Path(tmp))
        compress(model / "am/final.mdl", out / "am/final.mdl")
    (out / "phrases.txt").write_text("".join(f"{p}\t{label}\n" for p, label in sorted(commands.items())), "utf-8")
    digest = hashlib.sha256()
    for file in sorted(out.rglob("*")):
        if file.is_file():
            digest.update(file.read_bytes())
    (out / "uuid").write_text(digest.hexdigest())  # the app unpacks the model again when this changes
    print(len(commands), "phrases")


if __name__ == "__main__":
    main()
