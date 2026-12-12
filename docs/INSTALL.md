# Install IOL Craft (Windows, macOS, Linux)

> **Resumen en español.** Instalá el launcher oficial de Minecraft y corré **Java 26.4** una vez.
> Bajá el ZIP de este repo y copiá `release/versions/fabric-loader-0.20.1-26.4` a la carpeta
> `versions` y `release/mods/iolcraft-0.1.0.jar` a la carpeta `mods` de tu `.minecraft`. En el
> launcher creá una instalación con la versión **release fabric-loader-0.20.1-26.4**, jugá una vez,
> cerrá, y en `config/iolcraft.properties` poné `access_key=` con la clave que te pasamos por privado.
> El backend ya está en internet (Render): no hace falta instalar Python. La primera acción puede
> tardar ~50 s mientras el servidor se despierta.

This guide uses the **deployed backend** (`https://iolcraft-backend.onrender.com`), which is the mod's
default. You only need Minecraft, the mod and the access key. To run the backend on your own machine
instead, see [`LOCAL_BACKEND.md`](LOCAL_BACKEND.md).

## 1. Minecraft
1. Install the **official Minecraft launcher** and sign in.
2. Run **Java Edition 26.4** once (Play), so the launcher downloads that version. Close the game.

## 2. Get the files
Download this repo: <https://github.com/juop12/iolcraft> → **Code → Download ZIP**, and unzip it.
Everything you install is in its `release/` folder.

## 3. Copy them into your Minecraft folder

| System | Open the Minecraft folder |
|---|---|
| **Windows** | `Win + R` → type `%APPDATA%\.minecraft` → Enter |
| **macOS** | Finder → `Cmd + Shift + G` → `~/Library/Application Support/minecraft` |
| **Linux** | your file manager or terminal: `~/.minecraft` |

From the unzipped `release/` folder, copy:
- `versions/fabric-loader-0.20.1-26.4/` (the whole folder) **into** the Minecraft `versions/` folder.
- `mods/iolcraft-0.1.0.jar` **into** the Minecraft `mods/` folder (create `mods/` if it doesn't exist).

Put them *inside* those folders; don't replace the folders. On Linux from a terminal:
```bash
cp -r release/versions/fabric-loader-0.20.1-26.4 ~/.minecraft/versions/
mkdir -p ~/.minecraft/mods && cp release/mods/iolcraft-0.1.0.jar ~/.minecraft/mods/
```

## 4. Create the profile
Launcher → **Installations → New installation** → version **release fabric-loader-0.20.1-26.4**
→ name it *IOL Craft* → **Create**. The first launch downloads Fabric's small libraries automatically.

## 5. Add the access key
1. Play the *IOL Craft* profile once and close the game. This creates `config/iolcraft.properties`
   inside the Minecraft folder.
2. Open it with any text editor (Notepad, TextEdit, gedit) and make it:
   ```
   backend_url=https://iolcraft-backend.onrender.com
   access_key=<given to you privately by the team>
   ```
   The key is never published in the repo. Save the file.

## 6. Play
1. Start the *IOL Craft* profile and create a **new world with cheats on**.
2. Give yourself money: `/give @s emerald 64` (1 emerald = $1,000).
3. Find a village: `/locate structure #minecraft:village`, then `/tp @s <x> ~ <z>` with the
   coordinates it prints.
4. About 10 s after you arrive, the **Edificio IOL** is built next to the village. If it doesn't
   appear (crowded village), as world owner **right-click the village bell holding an emerald** to
   found it there.
5. Inside:
   - **Terminal IOL** = the lodestone on the dais: pick a type, an asset, buy or sell; you get a
     **Certificate**.
   - **Villagers** at their stalls show an offer over their head; right-click to see it and accept
     (a limit order; the certificate arrives when it executes).
   - **Bóveda**: open the trapdoor behind the Terminal, go down the ladder, right-click the **gold
     blocks** to see your portfolio, pending orders and stored items.
6. Near spawn there is the **Latverians monument**.

The first action after the server has been idle can take **~50 s** (Render free tier wakes up).

## Troubleshooting
| What you see | Fix |
|---|---|
| Menus say the backend refused / **401** | `access_key` missing or wrong in `config/iolcraft.properties` |
| Menus say there is no connection / backend error | The server is waking up: wait a minute and retry |
| No "IOL Craft loaded" on the title screen, no IOL features | You started the wrong profile: pick *fabric-loader-0.20.1-26.4* |
| Version 26.4 missing in the launcher | Run vanilla Java 26.4 once first (step 1) |
| No hall in a village | Wait 10 s nearby, or right-click the bell with an emerald (world owner) |

## Uninstall
Delete `mods/iolcraft-0.1.0.jar` and `versions/fabric-loader-0.20.1-26.4/` from the Minecraft folder
(and optionally `config/iolcraft.properties`). Your other installations never load mods.
