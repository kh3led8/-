package com.qinarabic.commands;

import android.content.Context;
import android.content.pm.PackageManager;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Climate and windows through the vehicle classes built into the car's Android.
 * They are absent from the SDK, so they are called by name. The driver allows them in Android's own dialog.
 */
final class Car {
    static final String[] WINDOWS = {"فتح كل النوافذ", "إغلاق كل النوافذ", "فتح النوافذ قليلًا", "فتح نافذة السائق",
            "إغلاق نافذة السائق", "فتح نافذة الراكب", "إغلاق نافذة الراكب"};
    static final String[] CLIMATE = {"تشغيل المكيف", "إطفاء المكيف", "أبرد", "أدفأ", "حرارة 22", "هواء أقوى",
            "هواء أضعف", "تدوير الهواء الداخلي", "إزالة ضباب الزجاج", "إيقاف إزالة الضباب"};
    static final String[] PERMISSIONS = {"android.permission.BYDAUTO_AC_COMMON", "android.permission.BYDAUTO_BODYWORK_COMMON"};

    private static final String AC = "ac.BYDAutoAcDevice", BODY = "bodywork.BYDAutoBodyworkDevice";
    // Window states. Order of the four windows: driver (front left), passenger, rear left, rear right.
    private static final int KEEP = 0, OPEN = 1, CLOSE = 2, VENT = 5;

    private final Context context;
    private final String classes;

    Car(Context context) {
        this(context, "android.hardware.bydauto.");
    }

    /** @param classes package of the vehicle classes; tests pass their own */
    Car(Context context, String classes) {
        this.context = context.getApplicationContext();
        this.classes = classes;
    }

    /** The permissions that this car asks its driver about and that are not allowed yet. */
    static List<String> missingPermissions(Context context) {
        List<String> missing = new ArrayList<>();
        for (String name : PERMISSIONS) {
            try {
                context.getPackageManager().getPermissionInfo(name, 0);
            } catch (PackageManager.NameNotFoundException e) {
                continue;
            }
            if (context.checkSelfPermission(name) != PackageManager.PERMISSION_GRANTED) missing.add(name);
        }
        return missing;
    }

    /** Does what the button says and returns the car's answer code; 0 means accepted. */
    int run(String label) throws Exception {
        switch (label) {
            case "فتح كل النوافذ": return windows(OPEN, OPEN, OPEN, OPEN);
            case "إغلاق كل النوافذ": return windows(CLOSE, CLOSE, CLOSE, CLOSE);
            case "فتح النوافذ قليلًا": return windows(VENT, VENT, VENT, VENT);
            case "فتح نافذة السائق": return windows(OPEN, KEEP, KEEP, KEEP);
            case "إغلاق نافذة السائق": return windows(CLOSE, KEEP, KEEP, KEEP);
            case "فتح نافذة الراكب": return windows(KEEP, OPEN, KEEP, KEEP);
            case "إغلاق نافذة الراكب": return windows(KEEP, CLOSE, KEEP, KEEP);
            case "تشغيل المكيف": return call(AC, "start", 0);
            case "إطفاء المكيف": return call(AC, "stop", 0);
            case "أبرد": return temperature(call(AC, "getTemprature", 1) - 1);
            case "أدفأ": return temperature(call(AC, "getTemprature", 1) + 1);
            case "حرارة 22": return temperature(call(AC, "getTemperatureUnit") == 0 ? 72 : 22);
            case "هواء أقوى": return fan(1);
            case "هواء أضعف": return fan(-1);
            case "تدوير الهواء الداخلي": return call(AC, "setAcCycleMode", 0, 1);
            case "إزالة ضباب الزجاج": return call(AC, "setAcDefrostState", 0, 1, 1);
            case "إيقاف إزالة الضباب": return call(AC, "setAcDefrostState", 0, 1, 0);
            default: throw new IllegalArgumentException(label);
        }
    }

    private int windows(int driver, int passenger, int rearLeft, int rearRight) throws Exception {
        return call(BODY, "setAllWindowState", driver, passenger, rearLeft, rearRight);
    }

    private int temperature(int degrees) throws Exception {
        int unit = call(AC, "getTemperatureUnit"); // 0 Fahrenheit, 1 Celsius
        int low = unit == 0 ? 64 : 17, high = unit == 0 ? 91 : 33;
        // One step past the end stays at the end; anything further is an error code, not a temperature.
        if (degrees < low - 1 || degrees > high + 1) throw new IllegalStateException("temperature " + degrees);
        return call(AC, "setAcTemperature", 0, Math.max(low, Math.min(high, degrees)), 0, unit);
    }

    private int fan(int step) throws Exception {
        int level = call(AC, "getAcWindLevel");
        if (level < 0 || level > 7) throw new IllegalStateException("fan " + level);
        return call(AC, "setAcWindLevel", 0, Math.max(1, Math.min(7, level + step)));
    }

    /** Calls a vehicle method that takes and returns whole numbers. */
    int call(String device, String name, int... values) throws Exception {
        Class<?>[] types = new Class<?>[values.length];
        Object[] arguments = new Object[values.length];
        for (int i = 0; i < values.length; i++) {
            types[i] = int.class;
            arguments[i] = values[i];
        }
        Class<?> type = Class.forName(classes + device);
        try {
            Object target = type.getMethod("getInstance", Context.class).invoke(null, context);
            Method method = type.getMethod(name, types);
            return (Integer) method.invoke(target, arguments);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof Exception) throw (Exception) e.getCause();
            throw e;
        }
    }
}
