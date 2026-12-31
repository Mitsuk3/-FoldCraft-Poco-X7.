package com.tungsten.fcl.control;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.SeekBar;
import java.util.ArrayList;
import java.util.Locale;

public final class AstraGameTools implements AutoCloseable {
    private final Activity activity;
    private final GameMenu menu;
    private final TextureView texture;
    private final Runnable refreshRate;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinearLayout panel;
    private final TextView monitor;
    private final ArrayList<Bitmap> replay = new ArrayList<>();
    private boolean foreground, recording, showing, sampled;
    private int frames;
    private long sampleAt, captureAt;
    private double fps;
    private long lastFrame, cpuAt, cpuWall;
    private double worstFrameMs, lastWorstMs, cpuPercent = -1;
    private int slowFrames, lastSlowFrames;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!foreground) return;
            long now = SystemClock.elapsedRealtime();
            long dt = now - sampleAt;
            if (dt > 0) {
                fps = frames * 1000.0 / dt;
                sampled = true;
            }
            lastWorstMs = worstFrameMs;
            lastSlowFrames = slowFrames;
            worstFrameMs = 0;
            slowFrames = 0;
            long cpu = android.os.Process.getElapsedCpuTime();
            if (cpuWall > 0 && now > cpuWall && cpu >= cpuAt) cpuPercent = 100.0 * (cpu - cpuAt) / (now - cpuWall);
            cpuAt = cpu;
            cpuWall = now;
            frames = 0;
            sampleAt = now;
            if (showing) monitor.setText(metrics());
            if (recording && now - captureAt >= 1000) {
                captureAt = now;
                capture();
            }
            handler.postDelayed(this, 1000);
        }
    };

    public AstraGameTools(Activity activity, GameMenu menu, TextureView texture, Runnable refreshRate) {
        this.activity = activity;
        this.menu = menu;
        this.texture = texture;
        this.refreshRate = refreshRate;
        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        Button open = new Button(activity);
        open.setText("ASTRA");
        open.setContentDescription("Ferramentas Astra");
        open.setTextSize(12);
        com.tungsten.fcl.control.view.AstraPixelControls.install(open,"");
        open.setOnClickListener(v -> settings());
        panel.addView(open, new LinearLayout.LayoutParams(dp(84), dp(48)));
        monitor = new TextView(activity);
        monitor.setTextColor(0xffeeeeee);
        monitor.setTextSize(11);
        monitor.setBackgroundColor(0xcc10131d);
        monitor.setPadding(dp(6), dp(4), dp(6), dp(4));
        monitor.setVisibility(View.GONE);
        panel.addView(monitor);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(-2, -2);
        lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.topMargin = dp(5);
        panel.setElevation(dp(10));
        menu.getBaseLayout().addView(panel, lp);
    }

    private int dp(int n) {
        return Math.round(n * activity.getResources().getDisplayMetrics().density);
    }
    public void frame() {
        if (!foreground) return;
        frames++;
        long now = SystemClock.elapsedRealtimeNanos();
        if (lastFrame > 0 && now > lastFrame) {
            double ms = (now - lastFrame) / 1000000.0;
            worstFrameMs = Math.max(worstFrameMs, ms);
            if (ms > 50.0) slowFrames++;
        }
        lastFrame = now;
    }
    public void resume() {
        foreground = true;
        sampled = false;
        lastFrame = 0;
        cpuWall = 0;
        cpuPercent = -1;
        worstFrameMs = 0;
        slowFrames = 0;
        frames = 0;
        sampleAt = SystemClock.elapsedRealtime();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000);
    }
    public void pause() {
        foreground = false;
        recording = false;
        handler.removeCallbacks(tick);
    }
    private String metrics() {
        ActivityManager am = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(memory);
        Intent battery = activity.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int temp = battery == null ? -1 : battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
        PowerManager pm = (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
        int thermal = Build.VERSION.SDK_INT >= 29 && pm != null ? pm.getCurrentThermalStatus() : -1;
        String[] states = {"normal","leve","moderado","severo","crítico","emergência","desligamento"};
        return "FPS apresentados: " + (sampled ? String.format(Locale.ROOT, "%.1f", fps) : "—")
                + "\nPior intervalo: " + (sampled ? String.format(Locale.ROOT, "%.1f ms", lastWorstMs) : "—")
                + " | >50 ms: " + lastSlowFrames
                + "\nCPU processo: " + (cpuPercent < 0 ? "—" : String.format(Locale.ROOT, "%.0f%% de um núcleo", cpuPercent))
                + "\nGPU / ping Minecraft: indisponíveis"
                + "\nRAM livre: " + (am == null ? "—" : memory.availMem / 1048576 + " MiB")
                + "\nBateria: " + (temp < 0 ? "—" : String.format(Locale.ROOT, "%.1f °C", temp / 10.0))
                + "\nTérmico: " + (thermal >= 0 && thermal < states.length ? states[thermal] : "indisponível");
    }
    private void settings() {
        String[] items = {
                "Smart FPS: " + (menu.getMenuSetting().isPocoAdaptive() ? "ativo" : "desativado"),
                "Thermal Control: " + (menu.getMenuSetting().isPocoThermal() ? "ativo" : "desativado"),
                "Live Monitor: " + (showing ? "ocultar" : "mostrar"),
                "Smart Controls — detectar mods e sugerir layout",
                "Frame Boost — taxa de atualização da tela",
                recording ? "Replay — parar captura" : "Replay — iniciar captura local",
                "Replay — visualizar últimos quadros",
                "Replay — apagar quadros",
                "Resolução: " + (menu.getMenuSetting().isAutoResolution() ? "automática" : "manual")
        };
        new AlertDialog.Builder(activity).setTitle("Astra Tools V0.44").setItems(items, (d, i) -> {
            if (i == 0) menu.setAstraAdaptation(!menu.getMenuSetting().isPocoAdaptive(), menu.getMenuSetting().isPocoThermal());
            if (i == 1) menu.setAstraAdaptation(menu.getMenuSetting().isPocoAdaptive(), !menu.getMenuSetting().isPocoThermal());
            if (i == 2) {
                showing = !showing;
                monitor.setVisibility(showing ? View.VISIBLE : View.GONE);
                if (showing) monitor.setText(metrics());
            }
            if (i == 3) chooseControls();
            if (i == 4) {
                new AlertDialog.Builder(activity).setTitle("Frame Boost — tela")
                        .setMessage("Solicita a maior taxa de atualização disponível. Não gera quadros intermediários nem aumenta o FPS real por interpolação.")
                        .setPositiveButton("Ativar", (x,w) -> menu.setAstraRefresh(true, refreshRate))
                        .setNeutralButton("Desativar", (x,w) -> menu.setAstraRefresh(false, refreshRate))
                        .setNegativeButton("Cancelar", null).show();
            }
            if (i == 5) {
                if (recording) {
                    recording = false;
                } else {
                    new AlertDialog.Builder(activity).setTitle("Replay local experimental")
                            .setMessage("Captura até 30 imagens do jogo em memória, uma por segundo, sem áudio ou envio. Pode incluir texto visível no jogo. Não é vídeo nem câmera livre.")
                            .setPositiveButton("Iniciar", (x,w) -> {
                                clearReplay();
                                recording = true;
                                captureAt = 0;
                            }).setNegativeButton("Cancelar", null).show();
                }
            }
            if (i == 6) viewReplay();
            if (i == 7) clearReplay();
            if (i == 8) resolution();
        }).setNegativeButton("Fechar", null).show();
    }

    private static final String[] RESOLUTION_MODES = {
            "Automática (recomendada)",
            "Automática com interface menor (telas grandes de mods)",
            "Manual 100%",
            "Manual 85%",
            "Manual 75%",
            "Manual 66%",
            "Manual 50%"
    };
    private static final double[] MANUAL_SCALES = {1.0, .85, .75, .66, .50};

    private int currentResolutionMode() {
        var setting = menu.getMenuSetting();
        if (setting.isAutoResolution()) {
            return setting.getAutoGuiHeight() >= com.tungsten.fcl.control.view.AutoResolution.ROOMY_MIN_GUI_HEIGHT ? 1 : 0;
        }
        for (int i = 0; i < MANUAL_SCALES.length; i++) {
            if (Math.abs(setting.getWindowScale() - MANUAL_SCALES[i]) < 0.005) return i + 2;
        }
        return -1;
    }

    private void resolution() {
        String info = activity instanceof com.tungsten.fcl.activity.JVMActivity game ? game.describeResolution() : "";
        TextView text = new TextView(activity);
        text.setText(info + "\n\nNo modo automático o Astra mede a área real do jogo (recorte da câmera, barras do sistema "
                + "e orientação) e escolhe uma resolução em que a interface do Minecraft cabe inteira e o toque cai "
                + "no lugar certo. Com uma tela do jogo aberta, a resolução não muda.");
        text.setTextSize(13);
        text.setPadding(dp(20), dp(12), dp(20), 0);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(text);
        new AlertDialog.Builder(activity).setTitle("Resolução do jogo").setView(scroll)
                .setPositiveButton("Mudar modo", (x, w) -> chooseResolution())
                .setNegativeButton("Fechar", null).show();
    }

    private void chooseResolution() {
        new AlertDialog.Builder(activity).setTitle("Modo de resolução")
                .setSingleChoiceItems(RESOLUTION_MODES, currentResolutionMode(), (d, i) -> {
                    if (i == 0) {
                        menu.setAstraResolution(true, com.tungsten.fcl.control.view.AutoResolution.DEFAULT_MIN_GUI_HEIGHT, Double.NaN);
                    } else if (i == 1) {
                        menu.setAstraResolution(true, com.tungsten.fcl.control.view.AutoResolution.ROOMY_MIN_GUI_HEIGHT, Double.NaN);
                    } else {
                        menu.setAstraResolution(false, 0, MANUAL_SCALES[i - 2]);
                    }
                    d.dismiss();
                    handler.postDelayed(this::resolution, 600);
                }).setNegativeButton("Cancelar", null).show();
    }
    private void chooseControls() {
        var choices = new ArrayList<com.tungsten.fcl.setting.Controller>();
        choices.addAll(com.tungsten.fcl.setting.Controllers.getControllers());
        if (choices.isEmpty()) return;
        String[] names = new String[choices.size()];
        int selected = -1;
        for (int i = 0; i < choices.size(); i++) {
            names[i] = choices.get(i).getName();
            if (choices.get(i) == menu.getController()) selected = i;
        }
        boolean jojo = false;
        if (menu.getBridge() != null && menu.getBridge().getGameDir() != null) {
            java.io.File mods = new java.io.File(menu.getBridge().getGameDir(), "mods");
            String[] files = mods.list();
            if (files != null) {
                for (String file : files) {
                    String lower = file.toLowerCase(Locale.ROOT);
                    if (lower.endsWith(".jar") && (lower.contains("jojo") || lower.contains("jcraft"))) jojo = true;
                }
            }
        }
        int suggested = -1;
        if (jojo) {
            for (int i = 0; i < names.length; i++) {
                String lower = names[i].toLowerCase(Locale.ROOT);
                if (lower.contains("jojo")) {
                    suggested = i;
                    break;
                }
            }
        }
        if (suggested >= 0) {
            names[suggested] = names[suggested] + " — sugerido (JoJo)";
        }
        new AlertDialog.Builder(activity).setTitle(jojo ? "Mods JoJo detectados — escolher layout" : "Layouts instalados")
                .setSingleChoiceItems(names, selected, (d,i) -> {
                    menu.setController(choices.get(i));
                    menu.refreshHotbarGeometry();
                    d.dismiss();
                }).setNegativeButton("Cancelar", null).show();
    }
    private void capture() {
        if (!texture.isAvailable() || !activity.hasWindowFocus()) return;
        try {
            Bitmap frame = texture.getBitmap(320, 180);
            if (frame == null) return;
            if (replay.size() == 30) replay.remove(0).recycle();
            replay.add(frame);
        } catch (RuntimeException ignored) {}
    }
    private void viewReplay() {
        recording = false;
        if (replay.isEmpty()) {
            new AlertDialog.Builder(activity).setMessage("Nenhuma captura disponível.").setPositiveButton("OK", null).show();
            return;
        }
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        ImageView image = new ImageView(activity);
        image.setAdjustViewBounds(true);
        content.addView(image, new LinearLayout.LayoutParams(-1, dp(160)));
        SeekBar seek = new SeekBar(activity);
        seek.setMax(replay.size() - 1);
        content.addView(seek);
        image.setImageBitmap(replay.get(0));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int n, boolean user) {
                if (n < replay.size()) image.setImageBitmap(replay.get(n));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        new AlertDialog.Builder(activity).setTitle("Replay de quadros locais")
                .setView(content).setPositiveButton("Fechar", null).show();
    }
    private void clearReplay() {
        recording = false;
        for (Bitmap b : replay) {
            b.recycle();
        }
        replay.clear();
    }
    @Override public void close() {
        pause();
        clearReplay();
        menu.getBaseLayout().removeView(panel);
    }
}
