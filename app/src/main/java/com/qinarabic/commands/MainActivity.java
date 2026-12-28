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
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Arabic buttons, and spoken Arabic, for the climate system and the windows. */
public class MainActivity extends Activity {
    private static final int CAR = 1, MICROPHONE = 2;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    Car car; // tests put their own here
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
        car = new Car(this);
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
        add(tools, "إذن الوصول إلى الاستخدام", Ui.GREY, this::openUsageAccess);

        GridLayout windows = section(page, "النوافذ — تأكد أن لا يد ولا رأس قرب الزجاج قبل الإغلاق");
        for (String label : Car.WINDOWS) add(windows, label, Ui.BLUE, () -> press(label));
        GridLayout climate = section(page, "المكيف");
        for (String label : Car.CLIMATE) add(climate, label, Ui.GREEN, () -> press(label));
        if (askForCar()) status.setText("جاهز. اضغط أي أمر.");
    }

    @Override protected void onStop() {
        voice.cancel();
        super.onStop();
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    /** True if the driver already allowed the vehicle permissions; asks for them otherwise. */
    private boolean askForCar() {
        List<String> missing = Car.missingPermissions(this);
        if (missing.isEmpty()) return true;
        status.setText("اسمح للتطبيق بالتحكم في المكيف والنوافذ.");
        requestPermissions(missing.toArray(new String[0]), CAR);
        return false;
    }

    /** Android's own list. DiPlay needs the permission to hide its floating map but offers no way to this page. */
    private void openUsageAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        } catch (ActivityNotFoundException | SecurityException e) {
            status.setText("هذه الشاشة لا توفّر صفحة إذن الوصول إلى الاستخدام.");
        }
    }

    private void talk() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            voice.toggle(this);
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MICROPHONE);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request == CAR) {
            status.setText(Car.missingPermissions(this).isEmpty() ? "تم السماح. اضغط أي أمر."
                    : "لم يُسمح بالتحكم في السيارة. اضغط أي أمر للسؤال من جديد، أو اسمح به من إعدادات التطبيق.");
        } else if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            status.setText("تم السماح بالميكروفون. اضغط زر الميكروفون وتكلّم.");
        } else {
            status.setText("الأوامر الصوتية تحتاج إلى إذن الميكروفون.");
        }
    }

    /** Does what the button with this label says. */
    void press(String label) {
        if (!askForCar()) return;
        status.setText("جارٍ التنفيذ: " + label);
        worker.execute(() -> {
            String result;
            try {
                int code = car.run(label);
                result = code == 0 ? "قبلت السيارة الأمر: " + label
                        : "لم تنفّذ السيارة الأمر: " + label + " (رمز " + code + ")";
            } catch (ClassNotFoundException e) {
                result = "هذه الشاشة ليست شاشة BYD.";
            } catch (Exception | LinkageError e) {
                result = "رفضت السيارة الأمر: " + label + "\n" + e;
            }
            String message = result;
            runOnUiThread(() -> status.setText(message));
        });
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

    private void add(GridLayout grid, String label, int color, Runnable action) {
        GridLayout.LayoutParams size = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        size.width = 0;
        grid.addView(Ui.button(this, label, color, action), size);
    }
}
