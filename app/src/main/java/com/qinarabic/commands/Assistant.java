package com.qinarabic.commands;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Gives commands by speaking Chinese to BYD's own assistant, through the car's speakers.
 * The car keeps climate and window control for its own apps, but the assistant obeys any voice.
 */
final class Assistant {
    static final Map<String, Integer> WINDOWS = new LinkedHashMap<>(), CLIMATE = new LinkedHashMap<>();
    static {
        WINDOWS.put("فتح كل النوافذ", R.raw.zh_windows_open);
        WINDOWS.put("إغلاق كل النوافذ", R.raw.zh_windows_close);
        WINDOWS.put("فتح النوافذ قليلًا", R.raw.zh_windows_vent);
        WINDOWS.put("فتح نافذة السائق", R.raw.zh_driver_open);
        WINDOWS.put("إغلاق نافذة السائق", R.raw.zh_driver_close);
        WINDOWS.put("فتح نافذة الراكب", R.raw.zh_passenger_open);
        WINDOWS.put("إغلاق نافذة الراكب", R.raw.zh_passenger_close);
        CLIMATE.put("تشغيل المكيف", R.raw.zh_ac_on);
        CLIMATE.put("إطفاء المكيف", R.raw.zh_ac_off);
        CLIMATE.put("أبرد", R.raw.zh_cooler);
        CLIMATE.put("أدفأ", R.raw.zh_warmer);
        CLIMATE.put("حرارة 22", R.raw.zh_temp_22);
        CLIMATE.put("هواء أقوى", R.raw.zh_fan_up);
        CLIMATE.put("هواء أضعف", R.raw.zh_fan_down);
        CLIMATE.put("تدوير الهواء الداخلي", R.raw.zh_recirculate);
        CLIMATE.put("إزالة ضباب الزجاج", R.raw.zh_defrost_on);
        CLIMATE.put("إيقاف إزالة الضباب", R.raw.zh_defrost_off);
    }

    /** The car may mute or filter out some kinds of sound while the assistant listens; the driver picks one that works. */
    static final int[] CHANNELS = {AudioAttributes.USAGE_MEDIA,
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, AudioAttributes.USAGE_ALARM};

    private final AudioManager audio;
    private MediaPlayer player;

    Assistant(Context context) {
        audio = context.getSystemService(AudioManager.class);
    }

    /** Speaks one command, cutting off an unfinished one. False if the sound cannot be played. */
    @SuppressWarnings("deprecation") // the replacement needs Android 8
    boolean say(Context context, int sound, int channel) {
        stop();
        AudioAttributes kind = new AudioAttributes.Builder().setUsage(CHANNELS[channel])
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        player = MediaPlayer.create(context.getApplicationContext(), sound, kind, audio.generateAudioSessionId());
        if (player == null) return false;
        player.setOnCompletionListener(done -> stop());
        // Pauses music. Losing focus to the assistant is expected and must not stop the command.
        audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
        player.start();
        return true;
    }

    private void stop() {
        if (player == null) return;
        player.release();
        player = null;
        audio.abandonAudioFocus(null);
    }
}
