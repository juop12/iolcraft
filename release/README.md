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
4. Our hosted server was turned off after the hackathon, so run the backend yourself
   ([docs/LOCAL_BACKEND.md](../docs/LOCAL_BACKEND.md)). Then edit `config/iolcraft.properties` in your
   Minecraft folder like [`config/iolcraft.properties.example`](config/iolcraft.properties.example):
   `backend_url=http://localhost:8000` and your own access key.

To uninstall, delete the jar and the `fabric-loader-0.20.1-26.4` folder. Your other installations never load
mods.

