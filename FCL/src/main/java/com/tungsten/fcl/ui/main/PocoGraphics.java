package com.tungsten.fcl.ui.main;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;
import android.util.AtomicFile;
import android.widget.Toast;

import com.mio.data.Renderer;
import com.tungsten.fcl.game.FCLGameRepository;
import com.tungsten.fcl.setting.Profile;
import com.tungsten.fcl.setting.Profiles;
import com.tungsten.fclauncher.utils.FCLPath;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.List;

/** Explicit, reversible presets; never silently reset the player's graphics settings on every launch. */
public final class PocoGraphics {
    private PocoGraphics() {}

    public static boolean useSystemVulkan(boolean current, String driverGpu) {
        return PocoGraphicsPolicy.systemVulkan(current, Build.MODEL, driverGpu);
    }

    public static void show(Context context) {
        if (!(context instanceof Activity activity)) {
            return;
        }
        Profile profile = Profiles.getSelectedProfile();
        String version = Profiles.getSelectedVersion();
        if (version == null) {
            Toast.makeText(context, "Selecione uma versão instalada.", Toast.LENGTH_LONG).show();
            return;
        }
        String[] choices = {"Mais FPS — 60 FPS, 60%, 4 chunks", "Estabilidade — 30 FPS, 70%, 6 chunks"};
        new AlertDialog.Builder(context).setTitle("Desempenho — Poco X7")
                .setItems(choices, (dialog, index) -> {
                    PocoGraphicsPolicy.Preset preset = PocoGraphicsPolicy.Preset.values()[index];
                    new AlertDialog.Builder(context).setTitle("Aplicar perfil?")
                            .setMessage("Para Minecraft 1.15.2. Seleciona Krypton Wrapper (OpenGL), reduz detalhes gráficos e altera a escala global do jogo. Desativa resolução fixa e a solicitação de taxa máxima da tela. Mantém mods, controles e mundos. As configurações anteriores são copiadas antes da primeira alteração.")
                            .setPositiveButton("Aplicar", (d, w) -> apply(activity, profile, version, preset))
                            .setNegativeButton("Cancelar", null).show();
                }).setNegativeButton("Cancelar", null).show();
    }

    private static void apply(Activity activity, Profile profile, String version, PocoGraphicsPolicy.Preset preset) {
        ProgressDialog progress = new ProgressDialog(activity);
        progress.setMessage("Aplicando perfil gráfico…");
        progress.setCancelable(false);
        progress.show();
        new Thread(() -> {
            String failure = null;
            try {
                FCLGameRepository repository = profile.getRepository();
                String mc = repository.getGameVersion(repository.getVersion(version)).orElse("");
                if (!"1.15.2".equals(mc)) {
                    throw new IOException("Este perfil foi preparado apenas para Minecraft 1.15.2.");
                }
                File game = repository.getRunDirectory(version);
                if (!game.isDirectory() && !game.mkdirs()) {
                    throw new IOException("Pasta do jogo indisponível.");
                }
                File options = new File(game, "options.txt");
                File menu = new File(FCLPath.FILES_DIR, "menu_setting.json");
                List<String> oldOptions = options.isFile()
                        ? Files.readAllLines(options.toPath(), StandardCharsets.UTF_8) : Collections.emptyList();
                JSONObject settings = menu.isFile()
                        ? new JSONObject(new String(Files.readAllBytes(menu.toPath()), StandardCharsets.UTF_8))
                        : new JSONObject();
                settings.put("windowScale", preset.scale);
                settings.put("forceResolution", false);
                settings.put("requestMaxRefreshRate", false);
                PowerManager manager = (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
                if (manager != null && manager.isSustainedPerformanceModeSupported()) {
                    settings.put("performanceMode", preset == PocoGraphicsPolicy.Preset.STABLE);
                }
                byte[] newOptions = (String.join("\n", PocoGraphicsPolicy.mergeOptions(oldOptions, preset)) + "\n")
                        .getBytes(StandardCharsets.UTF_8);
                byte[] newMenu = settings.toString(2).getBytes(StandardCharsets.UTF_8);
                backup(options);
                backup(menu);
                atomicWrite(options, newOptions);
                atomicWrite(menu, newMenu);
            } catch (Exception e) {
                failure = e.getMessage() == null ? "Falha ao aplicar perfil gráfico." : e.getMessage();
            }
            String error = failure;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || activity.isFinishing()) {
                    return;
                }
                progress.dismiss();
                if (error == null) {
                    profile.setRendererOverride(version, Renderer.ID_NGGL4ES);
                    Toast.makeText(activity, "Perfil aplicado. Inicie o jogo para testar.", Toast.LENGTH_LONG).show();
                } else {
                    new AlertDialog.Builder(activity).setTitle("Perfil não concluído").setMessage(error)
                            .setPositiveButton("OK", null).show();
                }
            });
        }, "PocoGraphicsPreset").start();
    }

    private static void backup(File file) throws IOException {
        File previous = new File(file.getPath() + ".poco-v06.bak");
        if (file.isFile() && !previous.exists()) {
            Files.copy(file.toPath(), previous.toPath());
        }
    }

    private static void atomicWrite(File file, byte[] bytes) throws IOException {
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream stream = atomic.startWrite();
        try {
            stream.write(bytes);
            atomic.finishWrite(stream);
        } catch (IOException | RuntimeException e) {
            atomic.failWrite(stream);
            throw e;
        }
    }
}
