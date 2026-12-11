package com.tungsten.fcl.ui.main;

import android.app.Activity;
import android.app.AlertDialog;
import com.tungsten.fcl.setting.Profiles;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

public final class AstraModDoctor {
    private AstraModDoctor() {}

    public static void show(Activity a) {
        var profile = Profiles.getSelectedProfile();
        String id = Profiles.getSelectedVersion();
        if (profile == null || id == null) return;
        File dir = new File(profile.getRepository().getRunDirectory(id), "mods");
        new Thread(() -> {
            ArrayList<String> warnings = new ArrayList<>();
            HashMap<String,String> ids = new HashMap<>();
            HashMap<String,java.util.Set<String>> dependencies = new HashMap<>();
            File[] jars = dir.listFiles(f -> f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".jar"));
            int count = jars == null ? 0 : jars.length;
            if (jars == null && dir.exists()) warnings.add("Não foi possível ler a pasta mods.");
            if (jars != null) {
                for (File f : jars) {
                    try (ZipFile zip = new ZipFile(f)) {
                        var meta = zip.getEntry("META-INF/mods.toml");
                        if (meta == null && zip.getEntry("fabric.mod.json") != null) {
                            warnings.add(f.getName() + ": metadados Fabric, confira o loader.");
                        }
                        if (meta == null) continue;
                        if (meta.getSize() > 262144) {
                            warnings.add(f.getName() + ": metadados muito grandes.");
                            continue;
                        }
                        String data;
                        try (InputStream in = zip.getInputStream(meta)) {
                            data = new String(in.readNBytes(262145), StandardCharsets.UTF_8);
                        }
                        if (data.length() > 262144) continue;
                        var parsed = org.tomlj.Toml.parse(data);
                        if (parsed.hasErrors()) {
                            warnings.add(f.getName() + ": mods.toml contém erros.");
                        } else {
                            var declared = parsed.getTable("dependencies");
                            if (declared != null) {
                                for (String idKey : declared.keySet()) {
                                    var array = declared.getArray(idKey);
                                    if (array == null) continue;
                                    for (int j = 0; j < array.size(); j++) {
                                        var dep = array.getTable(j);
                                        String target = dep.getString("modId");
                                        Boolean mandatory = dep.getBoolean("mandatory");
                                        String side = dep.getString("side");
                                        if (Boolean.TRUE.equals(mandatory) && !"SERVER".equalsIgnoreCase(side)
                                                && target != null && !target.equals("minecraft") && !target.equals("forge")) {
                                            dependencies.computeIfAbsent(f.getName(), k -> new java.util.TreeSet<>()).add(target);
                                        }
                                    }
                                }
                            }
                        }
                        var sections = Pattern.compile("(?ms)^\\s*\\[\\[mods\\]\\]\\s*(.*?)(?=^\\s*\\[\\[|\\z)").matcher(data);
                        while (sections.find()) {
                            var match = Pattern.compile("(?m)^\\s*modId\\s*=\\s*[\"']([a-z0-9_]+)[\"']").matcher(sections.group(1));
                            if (match.find()) {
                                String name = match.group(1);
                                String old = ids.putIfAbsent(name, f.getName());
                                if (old != null && !old.equals(f.getName())) warnings.add("ID duplicado " + name + ": " + old + " / " + f.getName());
                            }
                        }
                    } catch (Exception e) {
                        warnings.add(f.getName() + ": JAR ilegível ou inválido.");
                    }
                }
            }
            for (var entry : dependencies.entrySet()) {
                for (String dep : entry.getValue()) {
                    if (!ids.containsKey(dep)) warnings.add(entry.getKey() + ": dependência obrigatória não localizada: " + dep);
                }
            }
            String report = count + " JAR(s) inspecionado(s).\n" + (warnings.isEmpty() ? "Nenhum problema básico detectado." : String.join("\n", warnings.subList(0, Math.min(80, warnings.size()))))
                    + "\n\nConfere dependências Forge declaradas e IDs locais; bibliotecas embutidas, versões, mixins e execução podem exigir conferência manual.";
            a.runOnUiThread(() -> {
                if (!a.isFinishing() && !a.isDestroyed()) new AlertDialog.Builder(a)
                        .setTitle("Astra Mod Doctor").setMessage(report).setPositiveButton("OK", null).show();
            });
        }, "AstraModDoctor").start();
    }
}
