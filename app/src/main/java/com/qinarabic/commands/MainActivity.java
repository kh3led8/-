package com.qinarabic.commands;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.view.Display;
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.byd.autovoice.automata.AutomatedExecuteAidlInterface;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Arabic buttons that hand the matching Chinese phrase to the car's own voice assistant. */
public class MainActivity extends Activity implements ServiceConnection {
    static final String ASSISTANT = "com.byd.autovoice";
    static final String SERVICE = "com.byd.autovoice_common.utils.automated.service.AutomataTestService";
    static final String ARM = "com.byd.AUTOMATED_TEST_TASKS";
    static final String PERMISSION = "com.android.permission.BYD_AUTO_MATED_TEST";

    // {button label, phrase the assistant understands}
    static final String[][] WINDOWS = {
            {"فتح كل النوافذ", "打开全部车窗"},
            {"إغلاق كل النوافذ", "关闭全部车窗"},
            {"فتح النوافذ قليلًا", "打开全部车窗一点"},
            {"فتح نافذة السائق", "打开主驾车窗"},
            {"إغلاق نافذة السائق", "关闭主驾车窗"},
            {"فتح نافذة الراكب", "打开副驾车窗"},
            {"إغلاق نافذة الراكب", "关闭副驾车窗"},
    };
    static final String[][] CLIMATE = {
            {"تشغيل المكيف", "打开空调"},
            {"إطفاء المكيف", "关闭空调"},
            {"أبرد", "温度调低"},
            {"أدفأ", "温度调高"},
            {"حرارة 22", "空调温度调到22度"},
            {"هواء أقوى", "风量调大"},
            {"هواء أضعف", "风量调小"},
            {"تدوير الهواء الداخلي", "打开空调内循环"},
            {"إزالة ضباب الزجاج", "打开空调前除霜"},
            {"إيقاف إزالة الضباب", "关闭空调前除霜"},
    };

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private AutomatedExecuteAidlInterface assistant;
    private boolean registered;
    private ComponentName service;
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

        GridLayout windows = section(page, "النوافذ — تأكد أن لا يد ولا رأس قرب الزجاج قبل الإغلاق");
        for (String[] c : WINDOWS) add(windows, c[0], Ui.BLUE, () -> send(c[0], c[1]));
        GridLayout climate = section(page, "المكيف");
        for (String[] c : CLIMATE) add(climate, c[0], Ui.GREEN, () -> send(c[0], c[1]));
    }

    @Override protected void onStart() {
        super.onStart();
        connect();
    }

    @Override protected void onStop() {
        voice.cancel();
        disconnect();
        super.onStop();
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    private void connect() {
        disconnect();
        if (service == null) service = Report.commandService(this);
        if (service == null) {
            status.setText("مساعد هذه السيارة لا يستقبل الأوامر بالطريقة المعروفة. افتح «تقرير السيارة» وأرسله.");
            return;
        }
        arm();
        try {
            boolean found = bindService(new Intent().setComponent(service), this, BIND_AUTO_CREATE);
            registered = true;
            status.setText(found ? "جارٍ الاتصال بمساعد السيارة…"
                    : "المساعد موجود، لكن إصداره لا يوفّر استقبال الأوامر.");
        } catch (SecurityException e) {
            status.setText("مساعد السيارة رفض الاتصال:\n" + e.getMessage());
        }
    }

    private void disconnect() {
        if (registered) unbindService(this);
        registered = false;
        assistant = null;
    }

    /** The assistant ignores commands until it gets this broadcast. */
    private void arm() {
        sendBroadcast(new Intent(ARM).setPackage(service.getPackageName()).putExtra("TEST_TASKS", "1"));
    }

    private void talk() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            voice.toggle(this);
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 0);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            status.setText("تم السماح بالميكروفون. اضغط زر الميكروفون وتكلّم.");
        } else {
            status.setText("الأوامر الصوتية تحتاج إلى إذن الميكروفون.");
        }
    }

    /** Does what the button with this label does. */
    void press(String label) {
        for (String[][] group : new String[][][]{WINDOWS, CLIMATE}) {
            for (String[] c : group) if (c[0].equals(label)) send(c[0], c[1]);
        }
    }

    private void send(String label, String phrase) {
        AutomatedExecuteAidlInterface target = assistant;
        if (target == null) {
            connect();
            return;
        }
        arm();
        worker.execute(() -> {
            String result;
            try {
                target.c3(0, phrase);
                // The call returns nothing, so only the driver can tell whether the car obeyed.
                result = "أُرسل الأمر: " + label;
            } catch (RemoteException | RuntimeException e) {
                result = "فشل إرسال الأمر: " + label + "\n" + e;
            }
            String message = result;
            runOnUiThread(() -> status.setText(message));
        });
    }

    @Override public void onServiceConnected(ComponentName name, IBinder binder) {
        assistant = AutomatedExecuteAidlInterface.Stub.asInterface(binder);
        status.setText("متصل بمساعد السيارة. اضغط أي أمر.");
    }

    @Override public void onServiceDisconnected(ComponentName name) {
        assistant = null;
        status.setText("انقطع الاتصال بالمساعد. اضغط أي زر لإعادة الاتصال.");
    }

    @Override public void onNullBinding(ComponentName name) {
        status.setText("المساعد موجود، لكنه لا يقبل الأوامر من تطبيق آخر.");
    }

    private String assistantVersion() {
        try {
            return getPackageManager().getPackageInfo(service == null ? ASSISTANT : service.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private String deviceInfo() {
        boolean granted = checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
        StringBuilder displays = new StringBuilder();
        // Shows whether apps can reach the dashboard screen without ADB.
        for (Display display : getSystemService(DisplayManager.class).getDisplays()) {
            Display.Mode mode = display.getMode();
            displays.append("\ndisplay ").append(display.getDisplayId()).append(": ").append(display.getName())
                    .append(' ').append(mode.getPhysicalWidth()).append('x').append(mode.getPhysicalHeight());
        }
        return "Android " + Build.VERSION.RELEASE + "  |  " + Build.MODEL
                + "  |  autovoice " + assistantVersion() + "  |  permission " + (granted ? "OK" : "NO") + displays;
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
