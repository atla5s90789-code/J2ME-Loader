package com.nokia.mid.ui;

/** Nokia UI API: lights and vibration are accepted and ignored. */
public class DeviceControl {
    private DeviceControl() {}
    public static void setLights(int num, int level) {}
    public static void flashLights(long duration) {}
    public static void startVibra(int freq, long timeout) {}
    public static void stopVibra() {}
}
