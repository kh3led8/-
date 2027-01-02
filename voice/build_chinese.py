"""Speaks phrases_zh.tsv into res/raw. Each file wakes BYD's assistant, waits for it, then gives the command.

pip install sherpa-onnx numpy; needs ffmpeg and the folder of
https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_1 (Apache 2.0).
Usage: python build_chinese.py MODEL_FOLDER
"""
import pathlib
import subprocess
import sys

import numpy as np
import sherpa_onnx as so

here = pathlib.Path(__file__).parent
raw = here.parent / "app/src/main/res/raw"
model = sys.argv[1]
tts = so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(num_threads=4, kokoro=so.OfflineTtsKokoroModelConfig(
    model=f"{model}/model.int8.onnx", voices=f"{model}/voices.bin", tokens=f"{model}/tokens.txt",
    lexicon=f"{model}/lexicon-us-en.txt,{model}/lexicon-zh.txt", data_dir=f"{model}/espeak-ng-data", lang="zh"))))


def say(text):
    sound = np.array(tts.generate(text, sid=3, speed=0.95).samples)
    return sound / np.abs(sound).max() * 0.9


def silence(seconds):
    return np.zeros(int(tts.sample_rate * seconds))


wake = say("你好小迪")
for line in (here / "phrases_zh.tsv").read_text(encoding="utf8").splitlines():
    name, text = line.split("\t")
    # This car swallows the start of a sound: a phrase at 0.7 s was never heard, one at 4.4 s was. So the wake phrase
    # is said at both. 2.5 s lets the assistant answer. shortcut: fixed waits, change if another car is slower.
    lead = np.concatenate([silence(0.7), wake])
    lead = np.concatenate([lead, silence(4.4 - len(lead) / tts.sample_rate)])
    sound = np.concatenate([lead, wake, silence(2.5), say(text), silence(0.3)])
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "f32le", "-ar", str(tts.sample_rate), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "4", str(raw / f"zh_{name}.ogg")], input=sound.astype("<f4").tobytes(), check=True)
