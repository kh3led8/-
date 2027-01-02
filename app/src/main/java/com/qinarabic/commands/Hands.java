package com.qinarabic.commands;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Touches the screen in the driver's place. Works only after the driver turns it on in the car's Accessibility list. */
public class Hands extends AccessibilityService {
    /** The car's own three-finger swipes: up and down for temperature, sideways for the fan. {right, up} */
    static final Map<String, int[]> SWIPES = new LinkedHashMap<>();
    static {
        SWIPES.put("أبرد", new int[]{0, -1});
        SWIPES.put("أدفأ", new int[]{0, 1});
        SWIPES.put("هواء أقوى", new int[]{1, 0});
        SWIPES.put("هواء أضعف", new int[]{-1, 0});
    }

    private static final int LEARN_MS = 60_000, LOOK_EVERY_MS = 2_000, MAX_LINES = 600;
    private static final Set<String> SEEN = new LinkedHashSet<>();

    /** The running service, or null while the driver has it turned off. */
    static Hands on;
    /** True while a swipe is on its way, so our own buttons can ignore it. */
    static boolean swiping;

    private final Handler main = new Handler(Looper.getMainLooper());
    private long learnUntil;

    @Override protected void onServiceConnected() {
        on = this;
    }

    @Override public boolean onUnbind(Intent intent) {
        on = null;
        main.removeCallbacksAndMessages(null);
        swiping = false;
        return super.onUnbind(intent);
    }

    /** Swipes three fingers; tells whether the car took the touch, which is not proof that it obeyed. */
    void swipe(int right, int up, Consumer<Boolean> done) {
        DisplayMetrics screen = new DisplayMetrics();
        getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(screen);
        float dx = right * screen.widthPixels * 0.1f, dy = -up * screen.heightPixels * 0.15f;
        GestureDescription.Builder fingers = new GestureDescription.Builder();
        for (float at : new float[]{0.35f, 0.5f, 0.65f}) {
            float x = screen.widthPixels * at, y = screen.heightPixels * 0.5f;
            Path path = new Path();
            path.moveTo(x - dx, y - dy);
            path.lineTo(x + dx, y + dy);
            fingers.addStroke(new GestureDescription.StrokeDescription(path, 0, 300));
        }
        swiping = true;
        boolean sent = dispatchGesture(fingers.build(), new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription gesture) {
                finish(true);
            }

            @Override public void onCancelled(GestureDescription gesture) {
                finish(false);
            }

            private void finish(boolean ok) {
                // The last touch may still be waiting in our own window's queue.
                main.postDelayed(() -> swiping = false, 300);
                done.accept(ok);
            }
        }, main);
        if (!sent) {
            swiping = false;
            done.accept(false);
        }
    }

    /** For one minute, notes the names and places of the car's buttons, for the car report. */
    void learn() {
        boolean running = learning();
        learnUntil = SystemClock.elapsedRealtime() + LEARN_MS;
        if (running) return;
        synchronized (Hands.class) {
            SEEN.clear();
        }
        main.post(this::look);
    }

    // The report reads this on its own thread.
    static synchronized String seen() {
        return String.join("\n", SEEN);
    }

    private boolean learning() {
        return SystemClock.elapsedRealtime() < learnUntil;
    }

    private void look() {
        if (!learning()) {
            Toast.makeText(this, "انتهى التعلّم. افتح «تقرير السيارة» في تطبيق سيارتي.", Toast.LENGTH_LONG).show();
            return;
        }
        for (AccessibilityWindowInfo window : getWindows()) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null) continue;
            if (isCar(root.getPackageName())) note(root, "");
            else add("other window " + root.getPackageName());
        }
        main.postDelayed(this::look, LOOK_EVERY_MS);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!learning() || !isCar(event.getPackageName())) return;
        AccessibilityNodeInfo node = event.getSource();
        add(node == null ? "PRESSED " + event.getClassName() + " " + mask(event.getText())
                : "PRESSED " + describe(node));
    }

    @Override public void onInterrupt() { }

    private void note(AccessibilityNodeInfo node, String indent) {
        if (node.isVisibleToUser()) add(indent + describe(node));
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) note(child, indent + " ");
        }
    }

    private static synchronized void add(String line) {
        if (SEEN.size() < MAX_LINES) SEEN.add(line);
    }

    private static String describe(AccessibilityNodeInfo node) {
        Rect place = new Rect();
        node.getBoundsInScreen(place);
        return node.getPackageName() + " " + node.getClassName() + " id=" + node.getViewIdResourceName()
                + " text=" + mask(node.getText()) + " about=" + mask(node.getContentDescription())
                + (node.isClickable() ? " clickable" : "") + (node.isChecked() || node.isSelected() ? " chosen" : "")
                + " " + place.toShortString();
    }

    /** The car's own screens only, and none that could show calls, messages or contacts. */
    static boolean isCar(CharSequence name) {
        String app = String.valueOf(name);
        return (app.startsWith("com.byd.") || app.equals("com.android.systemui"))
                && !app.matches(".*(phone|dialer|contact|call|message|mms|bluetooth|account).*");
    }

    /** Hides anything that could be a phone, plate or account number. */
    static String mask(Object text) {
        return String.valueOf(text).replaceAll("\\d{4,}", "####");
    }
}
