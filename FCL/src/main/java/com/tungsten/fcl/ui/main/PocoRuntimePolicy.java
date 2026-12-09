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
