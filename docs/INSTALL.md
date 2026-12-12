# How to install IOL Craft

This works on **Windows, macOS and Linux** and takes about 10 minutes.

> **Our hosted server was turned off after HackaIOL 2026.** To play, also run the backend on your computer
> ([running the backend locally](LOCAL_BACKEND.md)) and use `backend_url=http://localhost:8000` in step 5.

> **En español, en corto:** instalá el launcher oficial de Minecraft y abrí la versión **Java 26.4** una vez.
> Bajá este repo como ZIP. Copiá `release/versions/fabric-loader-0.20.1-26.4` a la carpeta `versions` y
> `release/mods/iolcraft-0.1.0.jar` a la carpeta `mods` de tu carpeta de Minecraft. En el launcher creá una
> instalación con la versión **release fabric-loader-0.20.1-26.4**, jugá una vez y cerrá. Después, en
> `config/iolcraft.properties`, poné `backend_url=http://localhost:8000` y en `access_key=` la misma clave
> que `IOLCRAFT_ACCESS_KEY` de tu backend. El servidor público se apagó después de la hackatón, así que
> hace falta correr el backend propio (ver `LOCAL_BACKEND.md`).

## 1. Get Minecraft ready

1. Install the **official Minecraft launcher** and sign in.
2. Play **Java Edition 26.4** once, so the launcher downloads that version. Then close the game.

## 2. Download the mod

Go to <https://github.com/juop12/iolcraft>, click **Code → Download ZIP** and unzip it. Everything you need
is in its `release/` folder.

## 3. Copy two things into your Minecraft folder

First, open your Minecraft folder:

| System | How to open it |
|---|---|
| **Windows** | Press `Win + R`, type `%APPDATA%\.minecraft` and press Enter |
| **macOS** | In Finder press `Cmd + Shift + G` and paste `~/Library/Application Support/minecraft` |
| **Linux** | It's `~/.minecraft` |

Then, from the unzipped `release/` folder, copy:

- the folder `versions/fabric-loader-0.20.1-26.4/` **into** Minecraft's `versions/` folder
- the file `mods/iolcraft-0.1.0.jar` **into** Minecraft's `mods/` folder (create `mods` if it isn't there)

Put them *inside* those folders, don't replace the folders themselves.

On Linux you can do it from a terminal:
```bash
cp -r release/versions/fabric-loader-0.20.1-26.4 ~/.minecraft/versions/
mkdir -p ~/.minecraft/mods && cp release/mods/iolcraft-0.1.0.jar ~/.minecraft/mods/
```

## 4. Create the IOL Craft profile

In the launcher go to **Installations → New installation**, choose the version
**release fabric-loader-0.20.1-26.4**, name it *IOL Craft* and click **Create**.

## 5. Add your access key

1. Play the *IOL Craft* profile once, then close the game. This creates the file
   `config/iolcraft.properties` in your Minecraft folder.
2. Open that file with any text editor (Notepad, TextEdit…) and make it look like this:
   ```
   backend_url=http://localhost:8000
   access_key=the same value as IOLCRAFT_ACCESS_KEY in your backend/.env
   ```
   There's a commented example in [`release/config/iolcraft.properties.example`](../release/config/iolcraft.properties.example).
3. Save it. Treat the key like a password and never publish it.

## 6. Play!

1. Start the *IOL Craft* profile. The title screen should say **"IOL Craft loaded"**.
2. Create a **new world with cheats on**. Creative mode is easiest.
3. Give yourself some money: `/give @s emerald 64` (1 emerald = $1,000).
4. The **IOL building** appears about 32 blocks **south of spawn**: just walk south and look for the white
   building with the purple roof. Villages get their own building too, about 10 seconds after you arrive.
5. Inside the building:
   - **Terminal**: the lodestone on the platform in the middle. **Right-click** it to buy and sell. You get
     a **Certificate** for each purchase.
   - **Villagers** at their stalls show an offer over their heads. Right-click one to trade. When the
     order fills, the certificate arrives by itself.
   - **Bóveda**: open the trapdoor behind the Terminal and go down the ladder. Right-click the gold blocks to
     see your portfolio and pending orders.
6. Near spawn there's also the **Latverians monument**, the team's signature.

**Careful in creative mode:** a left click breaks blocks instantly, including the Terminal. Always
right-click it. If you break it anyway, the spawn building puts it back within about 10 seconds, or you can
type `/give @s minecraft:lodestone` and place it again.

## Something not working?

| What you see | What to do |
|---|---|
| "access key" error, or **401** | The `access_key` line in `config/iolcraft.properties` is missing or wrong |
| "No pude conectar…" or a connection error | The server is waking up. Wait a minute and try again |
| No "IOL Craft loaded" on the title screen | You opened the wrong profile. Pick *fabric-loader-0.20.1-26.4* |
| Version 26.4 isn't in the launcher | Play normal Java 26.4 once first (step 1) |
| "Supera el tope…" | That purchase is over the per-order limit. Buy fewer units |
| AL30 asks for a "DDJJ" | That bond needs a sworn declaration in IOL. Try a share or CEDEAR instead |

## Uninstall

Delete `mods/iolcraft-0.1.0.jar` and the `versions/fabric-loader-0.20.1-26.4/` folder from your Minecraft
folder. You can also delete `config/iolcraft.properties`. Your other Minecraft installations never load mods,
so they're not affected.

Want to run the server yourself? See [Running the backend locally](LOCAL_BACKEND.md).
