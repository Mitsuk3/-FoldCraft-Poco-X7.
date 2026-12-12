package com.tungsten.fcllibrary.util;

/** Density and control geometry are independent of the game framebuffer. */
public final class DpiGeometry {
    private DpiGeometry() { }

    public static boolean validCustom(int dpi) {
        return dpi == 0 || (dpi >= 120 && dpi <= 960);
    }

    public static int effective(int system, int percent, int custom) {
        int base = system > 0 ? system : 160;
        if (custom != 0 && validCustom(custom)) return custom;
        int scale = percent >= 75 && percent <= 200 ? percent : 100;
        return (int) Math.max(1, Math.min(1600, Math.round(base * scale / 100.0)));
    }

    public static int size(int requested, int extent) {
        return Math.max(1, Math.min(Math.max(1, extent), requested));
    }

    public static int position(int extent, int size, int permille) {
        return Math.round(Math.max(0, extent - size) * Math.max(0, Math.min(1000, permille)) / 1000f);
    }

    public static int permille(float pixel, int extent, int size) {
        if (!Float.isFinite(pixel) || extent <= size) return 0;
        return Math.max(0, Math.min(1000, Math.round(pixel * 1000f / (extent - size))));
    }
}
