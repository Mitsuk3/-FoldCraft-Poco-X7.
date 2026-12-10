package com.tungsten.fcl.ui;

import android.content.Context;

/** Independent visual profile; never overwrites user theme, game or mod settings. */
public final class AstraLayout {
    private static final String KEY = "astra_layout_jojo";

    private AstraLayout() {
    }

    public static boolean isJojo(Context context) {
        return context.getSharedPreferences("launcher", Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    public static void setJojo(Context context, boolean jojo) {
        context.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit()
                .putBoolean(KEY, jojo).apply();
    }
}
