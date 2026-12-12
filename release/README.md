# Install IOL Craft (Minecraft Java 26.4)

No Java and no installer needed: only the official Minecraft launcher with version 26.4.

1. **Open your minecraft folder**
   - macOS: Finder → Go → Go to Folder (Cmd+Shift+G) → `~/Library/Application Support/minecraft`
   - Windows: Win+R → `%APPDATA%\.minecraft`
2. **Copy two things from this `release/` folder into it**
   - `versions/fabric-loader-0.20.1-26.4/` → **into** your `versions` folder
   - `mods/iolcraft-*.jar` → **into** your `mods` folder (create `mods` if it doesn't exist)

   Put them *inside* those folders. Don't replace the folders themselves.
3. **Minecraft launcher** → Installations → New installation → version
   **release fabric-loader-0.20.1-26.4** → Create → Play.
   The first launch downloads Fabric's small libraries automatically.

Uninstall: delete the jar and the `fabric-loader-0.20.1-26.4` folder. Your other installations never load mods.
