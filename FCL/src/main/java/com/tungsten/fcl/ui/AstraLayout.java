package com.tungsten.fcl.ui;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;

/** Independent visual profile; never overwrites user theme, game or mod settings. */
public final class AstraLayout {
    private static final String KEY = "astra_layout_jojo";

    private AstraLayout() {
    }

    public static boolean isJojo(Context context) {
        return context.getSharedPreferences("launcher", Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    public static void enforceOrientation(Activity activity) {
        int target = isJojo(activity)
                ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        if (activity.getRequestedOrientation() != target) {
            activity.setRequestedOrientation(target);
        }
    }

    public static boolean needsLandscape(Activity activity, int width, int height) {
        return isJojo(activity) && width > 0 && height > width
                && activity.getResources().getConfiguration().orientation
                        != Configuration.ORIENTATION_LANDSCAPE;
    }

    public static void setJojo(Context context, boolean jojo) {
        context.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit()
                .putBoolean(KEY, jojo).apply();
    }
}
