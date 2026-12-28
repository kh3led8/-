package bydauto.bodywork;

import android.content.Context;

import bydauto.Log;

/** Fake with the method shapes that the car reported. */
public class BYDAutoBodyworkDevice {
    public static BYDAutoBodyworkDevice getInstance(Context context) { return new BYDAutoBodyworkDevice(); }
    public int setAllWindowState(int a, int b, int c, int d) { return Log.add("window", a, b, c, d); }
}
