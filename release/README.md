# Install IOL Craft

This folder has everything players need. The full step-by-step guide for Windows, macOS and Linux is in
**[docs/INSTALL.md](../docs/INSTALL.md)**.

The short version (you only need the official Minecraft launcher, with Java 26.4 played once):

1. Open your Minecraft folder:
   - Windows: `Win + R`, then `%APPDATA%\.minecraft`
   - macOS: in Finder, `Cmd + Shift + G`, then `~/Library/Application Support/minecraft`
   - Linux: `~/.minecraft`
2. Copy from this folder:
   - `versions/fabric-loader-0.20.1-26.4/` into your `versions` folder
   - `mods/iolcraft-0.1.0.jar` into your `mods` folder (create it if it's missing)
3. In the launcher: **Installations → New installation → release fabric-loader-0.20.1-26.4 → Create**.
   Play once, then close the game.
4. In `config/iolcraft.properties`, set `access_key=` to the key the team shared with you privately.

To uninstall, delete the jar and the `fabric-loader-0.20.1-26.4` folder. Your other installations never load
mods.

Want to run your own server? See [docs/LOCAL_BACKEND.md](../docs/LOCAL_BACKEND.md).
