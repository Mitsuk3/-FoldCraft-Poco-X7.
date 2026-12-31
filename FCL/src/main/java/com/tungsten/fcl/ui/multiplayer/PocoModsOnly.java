package com.tungsten.fcl.ui.multiplayer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;

/** Installs only verified root-level mod JARs, preserving the selected game and all other files. */
final class PocoModsOnly {
    private PocoModsOnly() {}

    private static boolean jar(Path p) {
        return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar");
    }

    private static String hash(Path p) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(p)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) {
                digest.update(buffer, 0, n);
            }
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) {
            hex.append(String.format(Locale.ROOT, "%02x", b & 255));
        }
        return hex.toString();
    }

    private static Map<String, Path> existing(Path mods) throws IOException {
        Map<String, Path> result = new LinkedHashMap<>();
        if (!Files.exists(mods, LinkOption.NOFOLLOW_LINKS)) return result;
        if (!Files.isDirectory(mods, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Pasta mods inválida.");
        try (var stream = Files.list(mods)) {
            for (Path p : (Iterable<Path>) stream::iterator) {
                if (!jar(p) || AstraOwnMods.own(p.getFileName().toString())) continue;
                if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) throw new IOException("JAR local inválido.");
                result.put(p.getFileName().toString(), p);
            }
        }
        return result;
    }

    /** Where the verified mod bytes come from: the full room ZIP or only the downloaded ranges. */
    interface Source {
        /** @return the mod's bytes, or null when the source does not have it */
        InputStream open(String name) throws IOException;
    }

    static Path apply(Path run, ZipFile archive, Map<String,String> required) throws Exception {
        return apply(run, name -> {
            var entry = archive.getEntry("overrides/mods/" + name);
            return entry == null || entry.isDirectory() ? null : archive.getInputStream(entry);
        }, required);
    }

    static Path apply(Path run, Source archive, Map<String,String> required) throws Exception {
        Path mods = run.resolve("mods");
        if (!Files.isDirectory(run, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Pasta do jogo inválida.");
        Map<String,String> filtered = new LinkedHashMap<>();
        for (var e : required.entrySet()) if (!AstraOwnMods.own(e.getKey())) filtered.put(e.getKey(), e.getValue());
        required = filtered;
        Map<String,Path> local = existing(mods);
        Set<String> unique = new HashSet<>();
        for (var e : required.entrySet()) {
            String name = e.getKey();
            if (!name.matches("[A-Za-z0-9._ +()\\-]{1,200}") || !jar(Paths.get(name))
                    || !unique.add(name.toLowerCase(Locale.ROOT)) || !e.getValue().matches("[0-9a-f]{64}"))
                throw new IOException("Nome ou hash de mod inválido.");
        }
        Map<String,Path> changes = new LinkedHashMap<>();
        for (var e : local.entrySet()) {
            if (!required.containsKey(e.getKey()) || !required.get(e.getKey()).equals(hash(e.getValue()))) {
                changes.put(e.getKey(), e.getValue());
            }
        }
        Path stage = Files.createTempDirectory(run, ".astra-mod-stage-");
        Path backup = null;
        List<Path> installed = new ArrayList<>();
        Map<Path,Path> moved = new LinkedHashMap<>();
        boolean createdMods = false;
        try {
            for (var e : required.entrySet()) {
                String name = e.getKey();
                if (local.containsKey(name) && !changes.containsKey(name)) continue;
                Path dest = stage.resolve(name);
                try (InputStream in = archive.open(name)) {
                    if (in == null) throw new IOException("Mod ausente: " + name);
                    Files.copy(in, dest);
                }
                if (!e.getValue().equals(hash(dest))) throw new IOException("Hash inválido: " + name);
            }
            if (!Files.exists(mods, LinkOption.NOFOLLOW_LINKS)) {
                Files.createDirectory(mods);
                createdMods = true;
            }
            if (!changes.isEmpty()) backup = Files.createTempDirectory(run, "astra-mods-backup-");
            for (var e : changes.entrySet()) {
                Path old = e.getValue(), saved = backup.resolve(e.getKey());
                Files.move(old, saved);
                moved.put(old, saved);
            }
            for (String name : required.keySet()) {
                Path src = stage.resolve(name);
                if (!Files.exists(src)) continue;
                Path dest = mods.resolve(name);
                Files.move(src, dest);
                installed.add(dest);
            }
            Map<String,Path> actual = existing(mods);
            if (!actual.keySet().equals(required.keySet())) throw new IOException("Lista final de mods divergente.");
            for (var e : actual.entrySet()) {
                if (!required.get(e.getKey()).equals(hash(e.getValue()))) throw new IOException("Hash final divergente.");
            }
            return backup;
        } catch (Exception error) {
            boolean restored = true;
            for (Path path : installed) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    error.addSuppressed(e);
                    restored = false;
                }
            }
            for (var e : moved.entrySet()) {
                try {
                    Files.move(e.getValue(), e.getKey());
                } catch (IOException ex) {
                    error.addSuppressed(ex);
                    restored = false;
                }
            }
            if (restored && createdMods) {
                try {
                    Files.deleteIfExists(mods);
                } catch (IOException e) {
                    error.addSuppressed(e);
                }
            }
            if (!restored) throw new IOException("Falha ao restaurar mods; preserve o backup: " + backup, error);
            throw error;
        } finally {
            try (var files = Files.list(stage)) {
                for (Path path : (Iterable<Path>) files::iterator) {
                    Files.deleteIfExists(path);
                }
            } catch (IOException ignored) {}
            try {
                Files.deleteIfExists(stage);
            } catch (IOException ignored) {}
        }
    }
}
