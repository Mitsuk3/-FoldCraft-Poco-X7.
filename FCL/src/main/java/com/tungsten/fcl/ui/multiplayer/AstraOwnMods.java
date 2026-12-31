package com.tungsten.fcl.ui.multiplayer;

import java.util.Locale;

/** Mods do próprio Astra (como o Astra Sentidos), que ficam só no celular e não entram na sala. */
public final class AstraOwnMods {
    private AstraOwnMods() {}

    public static boolean own(String fileName) {
        return fileName != null && fileName.toLowerCase(Locale.ROOT).startsWith("astra-sentidos");
    }
}
