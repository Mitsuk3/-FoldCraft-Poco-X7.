# Astra Launcher V0.41 — Android 11 multiplayer compatibility

- Fix NoSuchMethodError in PocoModsOnly.apply when syncing the host's mods: replace Java 11 Path.of with Android-compatible Paths.get.
- Replace Map.of in the multiplayer feedback link with HashMap for older Android devices.
- Preserve SHA-256 validation, backups, rollback, selected Minecraft/Forge and non-mod files.
- Add an Android instrumentation regression test for verified mod installation and preservation of game options. Test requires Android execution; not yet device-validated.
- Preserve V0.40 launcher music and all previous features. Version code 1380.
