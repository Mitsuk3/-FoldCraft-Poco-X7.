package com.tungsten.fcl.control.view;

public final class HotbarGeometry {
    private HotbarGeometry() {}
    public static int project(int guiUnits, int guiScale, int framebuffer, int display) {
        if (guiUnits <= 0 || guiScale <= 0 || framebuffer <= 0 || display <= 0) return 0;
        return Math.max(1, (int)Math.round((double)guiUnits * guiScale * display / framebuffer));
    }
    public static int slot(float x, float y, int width, int height) {
        if (width <= 0 || height <= 0 || !Float.isFinite(x) || !Float.isFinite(y)
                || x < 0 || y < 0 || x >= width || y >= height) return 0;
        return Math.min(9, 1 + (int)(x * 9.0 / width));
    }
}
