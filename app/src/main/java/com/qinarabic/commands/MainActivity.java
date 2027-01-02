package com.qinarabic.commands;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Display;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Arabic buttons, and spoken Arabic, for the climate system and the windows. */
public class MainActivity extends Activity {
    private static final int MICROPHONE = 1;

    private Assistant assistant;
    private Button channel;
    private TextView status;
    private final Voice voice = new Voice(new Voice.Listener() {
        @Override public void onStatus(String text) {
            status.setText(text);
        }

        @Override public void onCommand(String label) {
            press(label);
        }
    });

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        assistant = new Assistant(this);
        LinearLayout page = Ui.page(this);
        status = Ui.pinned(this);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(Ui.text(this, 14, Ui.MUTED, deviceInfo()));

        page.addView(Ui.button(this, "🎤 اضغط وتكلّم", Ui.BLUE, this::talk));

        GridLayout tools = section(page, "أدوات");
        add(tools, "دليل الرسائل الصينية", Ui.GREY, () -> startActivity(new Intent(this, GuideActivity.class)));
        add(tools, "استقبال ملفات من الآيفون", Ui.GREY, () -> startActivity(new Intent(this, FilesActivity.class)));
        add(tools, "تقرير السيارة", Ui.GREY,
                () -> startActivity(new Intent(this, FilesActivity.class).putExtra(FilesActivity.REPORT, true)));
        add(tools, "تفعيل لمس الشاشة", Ui.GREY, this::turnOnHands);
        add(tools, "تعلّم أزرار المكيف", Ui.GREY, this::learn);
        channel = add(tools, channelLabel(), Ui.GREY, this::nextChannel);

        GridLayout windows = section(page, "النوافذ — تأكد أن لا يد ولا رأس قرب الزجاج قبل الإغلاق");
        for (String label : Assistant.WINDOWS.keySet()) add(windows, label, Ui.BLUE, () -> press(label));
        GridLayout climate = section(page, "المكيف");
        for (String label : Assistant.CLIMATE.keySet()) add(climate, label, Ui.GREEN, () -> press(label));
        status.setText("جاهز. ارفع صوت الشاشة قليلًا، ثم اضغط أي أمر.");
    }

    @Override protected void onStop() {
        voice.cancel();
        super.onStop();
    }

    /** Our own swipe passes over this page too, and must not press the buttons under it. */
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        return Hands.swiping || super.dispatchTouchEvent(event);
    }

    private void turnOnHands() {
        if (Hands.on != null) {
            status.setText("لمس الشاشة مفعّل. جرّب: أبرد.");
            return;
        }
        status.setText("شغّل المفتاح بجانب «سيارتي بالعربي»، ثم ارجع إلى هنا.");
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (ActivityNotFoundException | SecurityException e) {
            status.setText("السيارة لا تفتح صفحة Accessibility من هنا.");
        }
    }

    private void learn() {
        if (Hands.on == null) {
            turnOnHands();
            return;
        }
        Hands.on.learn();
        status.setText("معك دقيقة: افتح صفحة المكيف فقط واضغط أزرارها، ثم ارجع وافتح «تقرير السيارة».");
    }

    private int channel() {
        return getPreferences(MODE_PRIVATE).getInt("channel", 0);
    }

    private String channelLabel() {
        return "طريقة الصوت: " + (channel() + 1) + " من " + Assistant.CHANNELS.length;
    }

    private void nextChannel() {
        getPreferences(MODE_PRIVATE).edit().putInt("channel", (channel() + 1) % Assistant.CHANNELS.length).apply();
        channel.setText(channelLabel());
    }

    private void talk() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            voice.toggle(this);
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MICROPHONE);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            status.setText("تم السماح بالميكروفون. اضغط زر الميكروفون وتكلّم.");
        } else {
            status.setText("الأوامر الصوتية تحتاج إلى إذن الميكروفون.");
        }
    }

    /** Does what the button with this label says: by touch where the car has a swipe for it, else through its assistant. */
    void press(String label) {
        int[] swipe = Hands.SWIPES.get(label);
        if (swipe != null && Hands.on != null) {
            status.setText("ألمس الشاشة: " + label);
            Hands.on.swipe(swipe[0], swipe[1], ok -> {
                if (!ok) status.setText("لم تقبل السيارة اللمس. لا تلمس الشاشة أثناء الأمر، وأعد المحاولة.");
            });
            return;
        }
        Integer sound = Assistant.WINDOWS.get(label);
        if (sound == null) sound = Assistant.CLIMATE.get(label);
        status.setText(assistant.say(this, sound, channel())
                ? "أقولها للسيارة بالصينية: " + label + "\nابقوا صامتين نحو 10 ثوانٍ."
                : "تعذّر تشغيل الصوت.");
    }

    private String deviceInfo() {
        StringBuilder displays = new StringBuilder();
        // Shows whether apps can reach the dashboard screen without ADB.
        for (Display display : getSystemService(DisplayManager.class).getDisplays()) {
            Display.Mode mode = display.getMode();
            displays.append("\ndisplay ").append(display.getDisplayId()).append(": ").append(display.getName())
                    .append(' ').append(mode.getPhysicalWidth()).append('x').append(mode.getPhysicalHeight());
        }
        return "Android " + Build.VERSION.RELEASE + "  |  " + Build.MODEL + displays;
    }

    private GridLayout section(LinearLayout page, String title) {
        TextView heading = Ui.text(this, 20, Color.WHITE, title);
        heading.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 4));
        page.addView(heading);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(Math.max(2, getResources().getConfiguration().screenWidthDp / 230));
        page.addView(grid);
        return grid;
    }

    private Button add(GridLayout grid, String label, int color, Runnable action) {
        GridLayout.LayoutParams size = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        size.width = 0;
        Button button = Ui.button(this, label, color, action);
        grid.addView(button, size);
        return button;
    }
}
