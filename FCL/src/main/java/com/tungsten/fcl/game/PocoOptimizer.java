package com.tungsten.fcl.game;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Perfil de desempenho do Poco X7 (Mali-G615) para as versões 1.16.5, 1.18.2 e 1.20.1.
 * Só ajusta o que o usuário deixou no padrão.
 */
public final class PocoOptimizer {

    /** Teto da memória automática: deixa RAM livre para o renderizador e o Android. */
    public static final int AUTO_MEMORY_LIMIT_MB = 3072;

    private PocoOptimizer() {
    }

    public static boolean isTarget(String gameVersion) {
        return "1.16.5".equals(gameVersion) || "1.18.2".equals(gameVersion) || "1.20.1".equals(gameVersion);
    }

    /** Ajusta o coletor de lixo para pausas curtas, salvo se o usuário já escolheu um. */
    public static List<String> javaArguments(List<String> userArguments) {
        List<String> result = new ArrayList<>(userArguments);
        boolean userChoseGc = userArguments.stream()
                .anyMatch(arg -> arg.startsWith("-XX:") && (arg.endsWith("GC") || arg.startsWith("-XX:G1")));
        if (!userChoseGc) {
            result.addAll(Arrays.asList(
                    "-XX:+UnlockExperimentalVMOptions",
                    "-XX:+UseG1GC",
                    "-XX:G1NewSizePercent=20",
                    "-XX:G1ReservePercent=20",
                    "-XX:MaxGCPauseMillis=50",
                    "-XX:G1HeapRegionSize=16M"));
        }
        return result;
    }

    /** Reduz as opções de vídeo pesadas sem aumentar nada que já esteja mais leve. */
    public static void applyVideoPreset(String gameVersion, Function<String, String> get,
                                        BiConsumer<String, String> set) {
        set.accept("renderDistance", String.valueOf(Math.min(parse(get.apply("renderDistance"), 8), 8)));
        if (!"1.16.5".equals(gameVersion)) {
            set.accept("simulationDistance", String.valueOf(Math.min(parse(get.apply("simulationDistance"), 5), 5)));
        }
        // 0 = todas, 1 = reduzidas, 2 = mínimas
        set.accept("particles", String.valueOf(Math.max(parse(get.apply("particles"), 1), 1)));
        set.accept("graphicsMode", "0");
        set.accept("renderClouds", "false");
        set.accept("entityShadows", "false");
    }

    private static int parse(String value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
