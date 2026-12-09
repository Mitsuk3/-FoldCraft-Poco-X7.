package com.tungsten.fcl.ui.main;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Minecraft 1.15.2 graphics presets. No changes to worlds, mods or server rules. */
public final class PocoGraphicsPolicy {
    private PocoGraphicsPolicy() {}

    public enum Preset {
        FPS(60, 0.60, 4, 0),
        STABLE(30, 0.70, 6, 2),
        ECO(30, 0.55, 4, 0),
        LOADING(30, 0.65, 3, 0),
        JOJO(30, 0.60, 3, 0);

        public final int fps;
        public final double scale;
        public final int chunks;
        public final int blend;

        Preset(int fps, double scale, int chunks, int blend) {
            this.fps = fps;
            this.scale = scale;
            this.chunks = chunks;
            this.blend = blend;
        }
    }

    public static boolean isPocoX7(String model) {
        return model != null && ("24095PCADG".equalsIgnoreCase(model)
                || "24095PCADI".equalsIgnoreCase(model) || "POCO X7".equalsIgnoreCase(model));
    }

    public static boolean systemVulkan(boolean current, String model, String driverGpu) {
        return current || (isPocoX7(model) && "adreno".equalsIgnoreCase(driverGpu));
    }

    public static Map<String, String> options(Preset preset) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("maxFps", Integer.toString(preset.fps));
        map.put("renderDistance", Integer.toString(preset.chunks));
        map.put("biomeBlendRadius", Integer.toString(preset.blend));
        map.put("fancyGraphics", "false");
        map.put("renderClouds", "false");
        map.put("enableVsync", "false");
        map.put("ao", "0");
        map.put("particles", preset == Preset.JOJO ? "2" : "1");
        map.put("entityShadows", "false");
        map.put("mipmapLevels", preset == Preset.LOADING || preset == Preset.JOJO ? "0" : "2");
        return map;
    }

    public static List<String> mergeOptions(List<String> existing, Preset preset) {
        Map<String, String> desired = options(preset);
        Set<String> found = new HashSet<>();
        List<String> result = new ArrayList<>();
        for (String line : existing) {
            int split = line.indexOf(':');
            String key = split < 0 ? "" : line.substring(0, split);
            if (desired.containsKey(key)) {
                if (found.add(key)) {
                    result.add(key + ":" + desired.get(key));
                }
            } else {
                result.add(line);
            }
        }
        for (Map.Entry<String, String> entry : desired.entrySet()) {
            if (found.add(entry.getKey())) {
                result.add(entry.getKey() + ":" + entry.getValue());
            }
        }
        return result;
    }
}
