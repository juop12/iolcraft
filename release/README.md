# Install IOL Craft (Minecraft Java 26.4)

Full step-by-step guide for **Windows, macOS and Linux**: [`../docs/INSTALL.md`](../docs/INSTALL.md).
Running your own backend: [`../docs/LOCAL_BACKEND.md`](../docs/LOCAL_BACKEND.md).

Short version (no Java or installer needed, only the official launcher with version 26.4 run once):

1. Open your Minecraft folder: Windows `Win+R` → `%APPDATA%\.minecraft`; macOS Finder `Cmd+Shift+G` →
   `~/Library/Application Support/minecraft`; Linux `~/.minecraft`.
2. Copy from this folder:
   - `versions/fabric-loader-0.20.1-26.4/` → **into** your `versions` folder
   - `mods/iolcraft-0.1.0.jar` → **into** your `mods` folder (create it if missing)
3. Launcher → Installations → New installation → **release fabric-loader-0.20.1-26.4** → Create → Play once.
4. In `config/iolcraft.properties` set `access_key=` to the key the team gives you privately
   (`backend_url` defaults to `https://iolcraft-backend.onrender.com`).

Uninstall: delete the jar and the `fabric-loader-0.20.1-26.4` folder. Your other installations never load mods.
