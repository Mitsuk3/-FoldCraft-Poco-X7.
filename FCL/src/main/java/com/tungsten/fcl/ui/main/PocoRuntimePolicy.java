package com.tungsten.fcl.ui.main;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

/** Pure policy; Android thermal status 3=severe, 1=light. */
public final class PocoRuntimePolicy {
    private PocoRuntimePolicy() {}

    public static final class Thermal {
        private boolean reduced;
        private long coolSince = -1;

        public boolean update(int status, long now) {
            if (status < 0 || status > 6) {
                // An unknown reading cannot prove continuous cooling.
                coolSince = -1;
                return false;
            }
            if (status >= 3) {
                coolSince = -1;
                if (!reduced) {
                    reduced = true;
                    return true;
                }
            } else if (reduced && status <= 1) {
                if (coolSince < 0 || now < coolSince) {
                    coolSince = now;
                }
                if (now - coolSince >= 60_000) {
                    reduced = false;
                    coolSince = -1;
                    return true;
                }
            } else {
                coolSince = -1;
            }
            return false;
        }

        public void pauseObservation() {
            coolSince = -1;
        }

        public double effectiveScale(double base) {
            if (!reduced || base <= 0.50) return base;
            return Math.max(0.50, base * 0.80);
        }
    }

    /** Leave native graphics, OS and launcher headroom; never raise the existing auto allocation. */
    public static int forgeHeapMiB(int currentMiB, int availableMiB) {
        if (currentMiB <= 0 || availableMiB <= 0) return currentMiB;
        int budget = Math.max(1536, Math.min(4096, availableMiB - 1280));
        return Math.min(currentMiB, (budget / 128) * 128);
    }

    /** Conservative opt-in adaptation based on presented frames, not server tick rate. */
    public static final class FrameBudget {
        private int level, low, good, severe;
        private static final int RECOVERY_SAMPLES = 18;
        public void observe(double fps) {
            if (!Double.isFinite(fps) || fps < 1 || fps > 240) {
                 pause(); return; }
            if (fps < 15) {
                good=0; low=0;
                if (++severe >= 2) {
                     level=3; severe=0; }
            } else if (fps < 23) {
                severe=0;
                good=0;
                if (++low >= 3) {
                     if (level < 2) level++; low=0; }
            } else if (fps >= 29) {
                low=0; severe=0;
                if (++good >= RECOVERY_SAMPLES) {
                     level=Math.max(0,level-1); good=0; }
            } else {
                 pause(); }
        }
        public void pause() {
             low=0; good=0; severe=0; }
        public double scale(double base) {
            if (base <= .50) return base;
            return Math.max(level == 3 ? .45 : .50,base*(1.0-.10*level));
        }
    }

    private static final Pattern SETTING = Pattern.compile("^(\\s*alwaysSetupTerrainOffThread\\s*=\\s*)(true|false)(\\s*(?:#.*)?)$");

    /** Update only the existing boolean in [client], preserving unrelated configuration.
     * Fail closed for unexpected or duplicate entries. */
    public static List<String> threadedTerrain(List<String> input, boolean enabled) {
        List<String> result = new ArrayList<>(input);
        boolean client = false;
        int count = 0;
        for (int i = 0; i < input.size(); i++) {
            String line = input.get(i);
            String text = line.trim();
            if (text.startsWith("[")) {
                client = text.matches("\\[client\\]\\s*(?:#.*)?");
            } else if (client) {
                Matcher match = SETTING.matcher(line);
                if (match.matches()) {
                    result.set(i, match.group(1) + enabled + match.group(3));
                    count++;
                }
            }
        }
        if (count != 1) throw new IllegalArgumentException("Configuração Forge inesperada: opção ausente ou duplicada.");
        return result;
    }
}
