package com.qinarabic.commands;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.ServiceInfo;
import android.os.Build;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** What this head unit lets apps do: enough to adapt the buttons to it, and nothing about its owner. */
final class Report {
    private static final int MAX_LENGTH = 60_000;
    private static final String CAR = "android.hardware.bydauto.";

    /** The assistant's command service, under whatever package name this car uses; null if there is none. */
    static ComponentName commandService(Context context) {
        String wanted = MainActivity.SERVICE.substring(MainActivity.SERVICE.lastIndexOf('.'));
        for (PackageInfo app : apps(context)) {
            if (app.services == null) continue;
            for (ServiceInfo service : app.services) {
                if (service.exported && service.name.endsWith(wanted)) {
                    return new ComponentName(app.packageName, service.name);
                }
            }
        }
        return null;
    }

    static String build(Context context) {
        PackageManager packages = context.getPackageManager();
        StringBuilder out = new StringBuilder();
        line(out, "Android " + Build.VERSION.RELEASE + " | " + Build.MODEL + " | " + Build.DISPLAY);
        line(out, "command service: " + commandService(context));

        line(out, "\n== permissions");
        for (PackageInfo app : apps(context)) {
            if (app.permissions == null) continue;
            for (PermissionInfo p : app.permissions) {
                if (p.name.contains("BYDAUTO_") || p.name.equals(MainActivity.PERMISSION)) {
                    line(out, p.name + " level=" + p.protectionLevel + " by " + app.packageName);
                }
            }
        }

        line(out, "\n== assistants");
        for (PackageInfo app : apps(context)) {
            String label = String.valueOf(app.applicationInfo.loadLabel(packages));
            String key = (app.packageName + " " + label).toLowerCase(Locale.ROOT);
            if (!key.matches("(?s).*(voice|speech|assistant|语音|小迪).*")) continue;
            line(out, "\n# " + app.packageName + " | " + label + " | " + app.versionName);
            components(out, "service", app.services);
            components(out, "receiver", app.receivers);
            components(out, "activity", app.activities);
            interfaces(out, context, app);
        }

        line(out, "\n== car classes");
        for (String name : new String[]{"ac.BYDAutoAcDevice", "bodywork.BYDAutoBodyworkDevice",
                "setting.BYDAutoSettingDevice", "BYDAutoDeviceManager"}) {
            methods(out, context.getClassLoader(), CAR + name);
        }
        return out.length() > MAX_LENGTH ? out.substring(0, MAX_LENGTH) + "\n(cut)" : out.toString();
    }

    private static List<PackageInfo> apps(Context context) {
        PackageManager packages = context.getPackageManager();
        List<PackageInfo> apps = new ArrayList<>();
        // One package at a time: asking for all components at once can exceed the binder limit.
        for (PackageInfo app : packages.getInstalledPackages(0)) {
            try {
                apps.add(packages.getPackageInfo(app.packageName, PackageManager.GET_SERVICES
                        | PackageManager.GET_RECEIVERS | PackageManager.GET_ACTIVITIES | PackageManager.GET_PERMISSIONS));
            } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                // Removed meanwhile, or too large to describe.
            }
        }
        return apps;
    }

    private static void components(StringBuilder out, String kind, ComponentInfo[] all) {
        if (all == null) return;
        for (ComponentInfo c : all) {
            if (!c.exported) continue;
            String guard = c instanceof ServiceInfo ? ((ServiceInfo) c).permission
                    : ((android.content.pm.ActivityInfo) c).permission;
            line(out, kind + " " + c.name + (guard == null ? "" : " needs " + guard));
        }
    }

    /** Names of the calls that the assistant's services offer. Only reads the class list; runs nothing. */
    @SuppressWarnings("deprecation")
    private static void interfaces(StringBuilder out, Context context, PackageInfo app) {
        try {
            @SuppressLint("WrongConstant") ClassLoader loader = context.createPackageContext(app.packageName,
                    Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY).getClassLoader();
            TreeSet<String> names = new TreeSet<>();
            for (String name : Collections.list(new dalvik.system.DexFile(app.applicationInfo.sourceDir).entries())) {
                if (name.startsWith("android.") || name.startsWith("com.google.")) continue;
                if (name.endsWith("$Stub")) names.add(name.substring(0, name.length() - 5));
                else if (name.contains("Automat")) line(out, "class " + name);
            }
            for (String name : names) methods(out, loader, name);
        } catch (Exception | LinkageError e) {
            line(out, "classes unreadable: " + e);
        }
    }

    private static void methods(StringBuilder out, ClassLoader loader, String name) {
        try {
            line(out, "interface " + name);
            for (Method m : Class.forName(name, false, loader).getDeclaredMethods()) {
                if (Modifier.isPublic(m.getModifiers())) {
                    line(out, "  " + m.getName() + Arrays.toString(m.getParameterTypes()));
                }
            }
        } catch (Exception | LinkageError e) {
            line(out, "  missing: " + e.getClass().getSimpleName());
        }
    }

    private static void line(StringBuilder out, String text) {
        out.append(text).append('\n');
    }
}
