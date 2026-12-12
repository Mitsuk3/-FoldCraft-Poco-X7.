package com.tungsten.fcl.ui.multiplayer;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PocoModsOnlyAndroidTest {
    @Test
    public void installVerifiedHostModAndPreserveGameFiles() throws Exception {
        File cache = InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir();
        Path run = Files.createTempDirectory(cache.toPath(), "astra-sync-test-");
        try {
            byte[] payload = {1, 2, 3, 4};
            Path options = run.resolve("options.txt");
            Files.write(options, new byte[]{42});
            Path archive = run.resolve("host.zip");
            try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(archive))) {
                out.putNextEntry(new ZipEntry("overrides/mods/test-mod.jar"));
                out.write(payload);
                out.closeEntry();
            }
            StringBuilder hash = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(payload))
                hash.append(String.format(Locale.ROOT, "%02x", b & 255));
            try (ZipFile zip = new ZipFile(archive.toFile())) {
                PocoModsOnly.apply(run, zip, Collections.singletonMap("test-mod.jar", hash.toString()));
            }
            assertArrayEquals(payload, Files.readAllBytes(run.resolve("mods").resolve("test-mod.jar")));
            assertArrayEquals(new byte[]{42}, Files.readAllBytes(options));
        } finally {
            try (java.util.stream.Stream<Path> paths = Files.walk(run)) {
                Path[] items = paths.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new);
                for (Path item : items) Files.deleteIfExists(item);
            }
        }
    }
}
