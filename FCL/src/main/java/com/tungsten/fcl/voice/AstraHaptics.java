package com.tungsten.fcl.voice;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Vibração por evento do jogo, pedida pelo mod Astra Sentidos pela porta local da sessão.
 * Cada tipo de evento tem um padrão próprio; a intensidade e cada tipo podem ser desligados.
 */
public final class AstraHaptics {
    public static final String[] KINDS = {"hurt", "hit", "behind", "death"};
    public static final String[] LABELS = {"Levar dano", "Acertar um golpe", "Mob atrás de você", "Morrer"};
    private final Context context;
    private final SharedPreferences prefs;
    private long lastAt;
    private volatile long lastEventAt;

    public AstraHaptics(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = context.getSharedPreferences("astra_haptics_v1", Context.MODE_PRIVATE);
    }

    public boolean enabled() {
        return prefs.getBoolean("enabled", true);
    }

    public void setEnabled(boolean value) {
        prefs.edit().putBoolean("enabled", value).apply();
    }

    public boolean kindEnabled(String kind) {
        return prefs.getBoolean("kind_" + kind, true);
    }

    public void setKindEnabled(String kind, boolean value) {
        prefs.edit().putBoolean("kind_" + kind, value).apply();
    }

    /** 1 fraca, 2 média, 3 forte. */
    public int strength() {
        int s = prefs.getInt("strength", 2);
        return s < 1 || s > 3 ? 2 : s;
    }

    public void setStrength(int value) {
        prefs.edit().putInt("strength", value).apply();
    }

    /** Quando o mod mandou o último evento (0 se nunca nesta sessão). */
    public long lastEventAt() {
        return lastEventAt;
    }

    /** @return erro curto, ou null quando aceitou o pedido. */
    public synchronized String play(String kind, double amount) {
        int index = -1;
        for (int i = 0; i < KINDS.length; i++) if (KINDS[i].equals(kind)) index = i;
        if (index < 0) return "unknown_kind";
        lastEventAt = System.currentTimeMillis();
        if (!enabled() || !kindEnabled(kind)) return null;
        long now = SystemClock.elapsedRealtime();
        if (!"death".equals(kind) && now - lastAt < 120) return null;
        lastAt = now;
        Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) return "no_vibrator";
        long[] timings = timings(kind, amount);
        int[] amplitudes = amplitudes(kind, amount, strength());
        if (Build.VERSION.SDK_INT >= 26) {
            boolean control = vibrator.hasAmplitudeControl();
            if (!control) for (int i = 0; i < amplitudes.length; i++) if (amplitudes[i] > 0) amplitudes[i] = VibrationEffect.DEFAULT_AMPLITUDE;
            vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1));
        } else {
            vibrator.vibrate(timings, -1);
        }
        return null;
    }

    /** Padrões: posições pares são pausas, ímpares vibração. */
    static long[] timings(String kind, double amount) {
        switch (kind) {
            case "hurt":
                return new long[]{0, (long) Math.round(60 + Math.min(10, Math.max(0, amount)) * 10)};
            case "hit":
                return new long[]{0, 22};
            case "behind":
                return new long[]{0, 35, 70, 35};
            default:
                return new long[]{0, 140, 90, 140, 90, 380};
        }
    }

    static int[] amplitudes(String kind, double amount, int strength) {
        double scale = strength == 1 ? 0.45 : strength == 3 ? 1.0 : 0.72;
        int strong = clamp(255 * scale), soft = clamp(120 * scale);
        switch (kind) {
            case "hurt":
                return new int[]{0, clamp((150 + Math.min(10, Math.max(0, amount)) * 10.5) * scale)};
            case "hit":
                return new int[]{0, soft};
            case "behind":
                return new int[]{0, soft, 0, strong};
            default:
                return new int[]{0, strong, 0, strong, 0, strong};
        }
    }

    private static int clamp(double v) {
        return (int) Math.max(1, Math.min(255, Math.round(v)));
    }
}
