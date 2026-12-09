# V0.7 experimental
- Adds optional Eco preset (30 FPS, 55% scale, 4 chunks) and Android thermal protection. Severe thermal status reduces the user's scale by 20%, floor 50% without increasing an already lower scale. Restore after 60 seconds light/none sampled every 5 seconds while foreground. Fixed resolution wins. No change to OS thermal limits, no actual temperatures or FPS measured.
- Forge 1.15.2 client config switch alwaysSetupTerrainOffThread; applies only to existing boolean under [client], preserves other lines, backs up original, can disable. This uses Forge's own terrain update threading, not a rewrite of chunk generation. Incompatible mods may require disabling.
- Original features retained. No mods added. APK CI and policy tests.
