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
        String[] choices = {"Mais FPS — 60 FPS, 60%, 4 chunks", "Estabilidade — 30 FPS, 70%, 6 chunks",
                "Economia — 30 FPS, 55%, 4 chunks", "Proteção térmica automática", "Chunks em thread separada (Forge)",
                "Carregamento prioritário — 30 FPS, 65% adaptável, 3 chunks", "JoJo Forge — 30 FPS, 60% adaptável, 3 chunks", "Astra Mod Doctor — verificar JARs"};
        new AlertDialog.Builder(context).setTitle("Desempenho — Poco X7")
                .setItems(choices, (dialog, index) -> {
                    if (index == 7) {
                        AstraModDoctor.show(activity);
                        return;
                    }
                    if (index == 3) {
                        thermalDialog(activity);
                        return;
                    }
                    if (index == 4) {
                        chunkDialog(activity, profile, version);
                        return;
                    }
                    PocoGraphicsPolicy.Preset preset = index == 5
                            ? PocoGraphicsPolicy.Preset.LOADING : index == 6 ? PocoGraphicsPolicy.Preset.JOJO : PocoGraphicsPolicy.Preset.values()[index];
                    new AlertDialog.Builder(context).setTitle("Aplicar perfil?")
                            .setMessage("Para Minecraft 1.15.2. Seleciona Krypton Wrapper (OpenGL), reduz detalhes gráficos e altera a escala global do jogo. Desativa resolução fixa e a solicitação de taxa máxima da tela. Mantém mods, controles e mundos. Ativa a proteção térmica automática, que pode ser desligada no menu Desempenho. As configurações anteriores são copiadas antes da primeira alteração."
                                    + (preset == PocoGraphicsPolicy.Preset.LOADING ? "\n\nUsa resolução adaptável de 45–65%, 3 chunks, mipmaps desligados e tenta ativar atualizações de terreno em thread separada no Forge, caso a configuração já exista. Se houver falhas gráficas, desative a opção pelo menu Desempenho." : (preset == PocoGraphicsPolicy.Preset.FPS ? "\n\nA resolução também poderá cair até 45% durante quedas graves de FPS." : preset == PocoGraphicsPolicy.Preset.JOJO ? "\n\nPerfil JoJo: partículas mínimas do Minecraft, mipmaps desligados, resolução adaptável e três chunks. Tenta ativar o processamento de terreno em thread separada se o Forge já tiver essa opção; desative no menu se houver falhas. RAM automática com reserva para Android/GPU. Efeitos próprios do mod podem ignorar as opções; não altera poderes nem IA." : "")))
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
                com.tungsten.fclcore.game.Version resolved = repository.getVersion(version).resolve(repository);
                String mc = repository.getGameVersion(resolved).orElse("");
                boolean forge = resolved.getLibraries().stream().anyMatch(l -> l.getName().startsWith("net.minecraftforge:forge:"));
                if (preset == PocoGraphicsPolicy.Preset.JOJO && !forge) {
                    throw new IOException("Selecione Forge 1.15.2 para o perfil JoJo.");
                }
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
                    settings.put("performanceMode", preset != PocoGraphicsPolicy.Preset.FPS);
                }
                // Every explicitly selected Poco preset receives thermal protection; users may disable it in Performance.
                settings.put("pocoThermal", true);
                settings.put("pocoAdaptive", preset == PocoGraphicsPolicy.Preset.LOADING || preset == PocoGraphicsPolicy.Preset.FPS || preset == PocoGraphicsPolicy.Preset.JOJO);
                byte[] newOptions = (String.join("\n", PocoGraphicsPolicy.mergeOptions(oldOptions, preset)) + "\n")
                        .getBytes(StandardCharsets.UTF_8);
                byte[] newMenu = settings.toString(2).getBytes(StandardCharsets.UTF_8);
                backup(options);
                backup(menu);
                atomicWrite(options, newOptions);
                atomicWrite(menu, newMenu);
                // Only the explicitly chosen loading preset enables Forge's experimental terrain thread.
                if (forge && (preset == PocoGraphicsPolicy.Preset.LOADING || preset == PocoGraphicsPolicy.Preset.JOJO)) {
                    File config = new File(game, "config/forge-client.toml");
                    if (config.isFile()) {
                        try {
                            List<String> lines = Files.readAllLines(config.toPath(), StandardCharsets.UTF_8);
                            List<String> changed = PocoRuntimePolicy.threadedTerrain(lines, true);
                            File previous = new File(config.getPath() + ".poco-v07.bak");
                            if (!previous.exists()) {
                                Files.copy(config.toPath(), previous.toPath());
                            }
                            atomicWrite(config, (String.join("\n", changed) + "\n").getBytes(StandardCharsets.UTF_8));
                        } catch (Exception e) {
                            android.util.Log.w("PocoGraphics", "Terrain setting unavailable; retained existing configuration", e);
                        }
                    }
                }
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

    private static void thermalDialog(Activity activity) {
        new AlertDialog.Builder(activity).setTitle("Proteção térmica automática")
                .setMessage("Opcional, no Android 10 ou superior. Durante calor severo, reduz temporariamente a escala em 20%; restaura após 60 segundos de condição leve ou normal. Não altera a resolução fixa nem aumenta uma escala já baixa.")
                .setPositiveButton("Ativar", (d, w) -> saveThermal(activity, true))
                .setNeutralButton("Desativar", (d, w) -> saveThermal(activity, false))
                .setNegativeButton("Cancelar", null).show();
    }

    private static void saveThermal(Activity activity, boolean enabled) {
        new Thread(() -> {
            String result;
            try {
                File menu = new File(FCLPath.FILES_DIR, "menu_setting.json");
                JSONObject settings = menu.isFile()
                        ? new JSONObject(new String(Files.readAllBytes(menu.toPath()), StandardCharsets.UTF_8))
                        : new JSONObject();
                settings.put("pocoThermal", enabled);
                backup(menu);
                atomicWrite(menu, settings.toString(2).getBytes(StandardCharsets.UTF_8));
                result = enabled ? "Proteção térmica ativada para a próxima partida." : "Proteção térmica desativada.";
            } catch (Exception e) {
                result = "Não foi possível salvar a proteção térmica.";
            }
            String message = result;
            activity.runOnUiThread(() -> Toast.makeText(activity, message, Toast.LENGTH_LONG).show());
        }, "PocoThermalSetting").start();
    }

    private static void chunkDialog(Activity activity, Profile profile, String version) {
        new AlertDialog.Builder(activity).setTitle("Atualizações de chunks — Forge")
                .setMessage("Opção experimental nativa do Forge 1.15.2. Envia atualizações do terreno para a thread de chunks. Pode reduzir picos na renderização, mas mods incompatíveis podem causar falhas. Não muda a geração do mundo. Reinicie o jogo para aplicar.")
                .setPositiveButton("Ativar", (d, w) -> saveChunks(activity, profile, version, true))
                .setNeutralButton("Desativar", (d, w) -> saveChunks(activity, profile, version, false))
                .setNegativeButton("Cancelar", null).show();
    }

    private static void saveChunks(Activity activity, Profile profile, String version, boolean enabled) {
        new Thread(() -> {
            String result;
            try {
                FCLGameRepository repository = profile.getRepository();
                com.tungsten.fclcore.game.Version resolved = repository.getVersion(version).resolve(repository);
                if (!"1.15.2".equals(repository.getGameVersion(resolved).orElse(""))
                        || resolved.getLibraries().stream().noneMatch(l -> l.getName().startsWith("net.minecraftforge:forge:"))) {
                    throw new IOException("Selecione Minecraft Forge 1.15.2.");
                }
                File config = new File(repository.getRunDirectory(version), "config/forge-client.toml");
                if (!config.isFile()) {
                    throw new IOException("Inicie e feche o Forge uma vez para gerar o arquivo de configuração.");
                }
                List<String> lines = Files.readAllLines(config.toPath(), StandardCharsets.UTF_8);
                List<String> changed = PocoRuntimePolicy.threadedTerrain(lines, enabled);
                File previous = new File(config.getPath() + ".poco-v07.bak");
                if (!previous.exists()) {
                    Files.copy(config.toPath(), previous.toPath());
                }
                atomicWrite(config, (String.join("\n", changed) + "\n").getBytes(StandardCharsets.UTF_8));
                result = enabled ? "Atualizações de terreno em thread separada ativadas." : "Atualizações de terreno restauradas ao modo padrão.";
            } catch (Exception e) {
                result = e.getMessage() == null ? "Não foi possível alterar a configuração Forge." : e.getMessage();
            }
            String message = result;
            activity.runOnUiThread(() -> Toast.makeText(activity, message, Toast.LENGTH_LONG).show());
        }, "PocoChunkSetting").start();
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
