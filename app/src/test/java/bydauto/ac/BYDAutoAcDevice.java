package bydauto.ac;

import android.content.Context;

import bydauto.Log;

/** Fake with the method shapes that the car reported. */
public class BYDAutoAcDevice {
    public static BYDAutoAcDevice getInstance(Context context) { return new BYDAutoAcDevice(); }
    public int getTemprature(int area) { return 24; }
    public int getTemperatureUnit() { return 1; }
    public int getAcWindLevel() { return 7; }
    public int start(int source) { return Log.add("start", source); }
    public int stop(int source) { return Log.add("stop", source); }
    public int setAcTemperature(int a, int b, int c, int d) { return Log.add("temperature", a, b, c, d); }
    public int setAcWindLevel(int a, int b) { return Log.add("fan", a, b); }
    public int setAcCycleMode(int a, int b) { return Log.add("cycle", a, b); }
    public int setAcDefrostState(int a, int b, int c) { return Log.add("defrost", a, b, c); }
}
