package com.qinarabic.commands;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.AssetManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.StorageService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/** Listens once and names the button that was spoken. Works offline; the sound never leaves the car. */
final class Voice {
    interface Listener {
        void onStatus(String text);

        /** The label of the button to press. */
        void onCommand(String label);
    }

    private static final int RATE = 16000, CHUNK = RATE / 5, MAX_SECONDS = 6;
    private static final double SURE = 0.8;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private Model model;
    private volatile boolean recording;
    private volatile boolean cancelled;
    private boolean busy;

    Voice(Listener listener) {
        this.listener = listener;
    }

    /** Starts listening; a second call ends the recording early. */
    void toggle(Context context) {
        if (busy) {
            recording = false;
            return;
        }
        busy = true;
        if (model != null) {
            listen(context);
            return;
        }
        listener.onStatus("جارٍ تجهيز الأوامر الصوتية… أول مرة تأخذ وقتًا أطول.");
        StorageService.unpack(context, "voice", "voice", ready -> {
            model = ready;
            listen(context);
        }, e -> finish("تعذّر تجهيز الأوامر الصوتية: " + e.getMessage(), null));
    }

    /** Ends the recording and drops whatever was being said. */
    void cancel() {
        recording = false;
        cancelled = busy;
    }

    private void listen(Context context) {
        if (cancelled) {
            finish(null, null);
            return;
        }
        recording = true;
        AssetManager assets = context.getAssets();
        // Recording has its own thread, so a slow screen falls behind instead of losing sound.
        BlockingQueue<short[]> sound = new LinkedBlockingQueue<>();
        new Thread(() -> record(sound), "voice-record").start();
        new Thread(() -> recognize(assets, sound), "voice-recognize").start();
    }

    @SuppressLint("MissingPermission") // MainActivity asks before calling toggle().
    private void record(BlockingQueue<short[]> sound) {
        AudioRecord mic = null;
        try {
            int size = Math.max(CHUNK * 4, AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT));
            mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, size);
            mic.startRecording();
            main.post(() -> listener.onStatus("تكلّم الآن… مثل: شغل المكيف"));
            for (int i = 0; recording && i < MAX_SECONDS * RATE / CHUNK; i++) {
                short[] chunk = new short[CHUNK];
                if (mic.read(chunk, 0, CHUNK) < CHUNK) break;
                sound.add(chunk);
            }
        } catch (IllegalStateException | IllegalArgumentException e) {
            // No usable microphone: the recognizer gets no sound and says so.
        } finally {
            if (mic != null) mic.release();
            recording = false;
            sound.add(new short[0]); // end of recording
            main.post(() -> { if (!cancelled) listener.onStatus("جارٍ الفهم…"); });
        }
    }

    private void recognize(AssetManager assets, BlockingQueue<short[]> sound) {
        try (Recognizer recognizer = new Recognizer(model, RATE)) {
            recognizer.setWords(true);
            Map<String, String> phrases = phrases(assets);
            int peak = 0;
            String json = null;
            for (short[] chunk = sound.take(); json == null && chunk.length > 0; chunk = sound.take()) {
                for (short sample : chunk) peak = Math.max(peak, Math.abs(sample));
                // True after a pause; an empty result means nobody has spoken yet.
                if (recognizer.acceptWaveForm(chunk, chunk.length)) {
                    String result = recognizer.getResult();
                    if (!new JSONObject(result).optString("text").isEmpty()) json = result;
                }
            }
            recording = false;
            if (json == null) json = recognizer.getFinalResult();
            String heard = new JSONObject(json).optString("text").replace("[unk]", "").trim();
            String label = command(json, phrases);
            if (label != null) finish("سمعت: " + heard, label);
            else if (peak == 0) finish("الميكروفون لا يعطي صوتًا. ربما يستخدمه تطبيق آخر.", null);
            else if (heard.isEmpty()) finish("لم أفهم أمرًا. اضغط وتكلّم من جديد.", null);
            else finish("لم أتأكد. هل قلت: " + heard + "؟ اضغط وأعد الأمر.", null);
        } catch (IOException | JSONException | InterruptedException e) {
            recording = false;
            finish("تعذّر فهم الصوت: " + e.getMessage(), null);
        }
    }

    private void finish(String status, String label) {
        main.post(() -> {
            busy = false;
            if (cancelled) {
                cancelled = false;
                return;
            }
            listener.onStatus(status);
            if (label != null) listener.onCommand(label);
        });
    }

    /** The button for a recognizer result, or null if it is not exactly one command heard clearly. */
    static String command(String json, Map<String, String> phrases) throws JSONException {
        JSONObject result = new JSONObject(json);
        JSONArray words = result.optJSONArray("result");
        if (words == null) return null;
        for (int i = 0; i < words.length(); i++) {
            if (words.getJSONObject(i).getDouble("conf") < SURE) return null;
        }
        return phrases.get(result.optString("text"));
    }

    static Map<String, String> phrases(AssetManager assets) throws IOException {
        Map<String, String> phrases = new HashMap<>();
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(assets.open("voice/phrases.txt"), StandardCharsets.UTF_8))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                String[] pair = line.split("\t");
                phrases.put(pair[0], pair[1]);
            }
        }
        return phrases;
    }
}
