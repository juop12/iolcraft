# IOL Craft

<p align="center"><img src="docs/img/iolcraft-logo.jpg" width="360" alt="IOL Craft logo"></p>

**Learn to invest by playing Minecraft.** IOL Craft is a Minecraft mod that puts a small stock exchange in
your world. Your emeralds become pesos, villagers turn into traders, and every trade you make goes to
InvertirOnline (IOL) for real, inside IOL's practice account.

Made by team **Latverians** for **HackaIOL 2026** (ITBA × IOL Inversiones).

## 🎬 Trailer

<p align="center">
  <a href="docs/trailer/IOL_Craft_Trailer_HackaIOL_2026.mp4">
    <img src="docs/trailer/poster.jpg" width="720" alt="IOL Craft trailer: click to watch">
  </a>
  <br>
  <b><a href="docs/trailer/IOL_Craft_Trailer_HackaIOL_2026.mp4">▶ Watch the trailer (58 s)</a></b>
</p>

## What you can do in the game

- **Visit the IOL building.** A white stone exchange with columns and a purple roof that says IOL. One
  appears near spawn in every world, and another one in each village.
- **Check prices on the Pizarra.** A board inside the building with live prices for shares, CEDEARs,
  bonds and a fund.
- **Buy and sell at the Terminal.** Right-click the lodestone in the middle of the hall. Pick an asset, see
  its price in emeralds, today's change and its yearly high and low, then buy or sell. You can also set a
  stop loss or a take profit.
- **Trade with villagers.** Each villager at a stall shows an offer over its head, like *"Vendo YPF a 6
  esmeraldas"*. Right-click it and a normal Minecraft trade window opens. Accepting sends a limit order,
  and when it fills, your certificate shows up in your inventory by itself.
- **Get advice.** The cleric comments on your portfolio. The nitwit repeats yesterday's hype, as an example
  of what *not* to do.
- **Keep your certificates.** Every investment is a **Certificate**, a named paper item showing what you
  bought, how much and at what price. A secret vault (the **Bóveda**) under the hall shows your portfolio
  and pending orders.

1 emerald = $1,000 pesos.

## Is any real money involved?

No. The mod only uses **IOL's simulator**, the practice account the hackathon gave us. The orders are
real IOL orders, but the money is not. Before sending any order, the backend also checks that the
account really is the simulator one. If it isn't, nothing is sent.

The villagers' reasons are written by an AI. They are part of the game, not financial advice.

## Play it

> **The hackathon is over, and our hosted server has been turned off.** You can still play by running the
> backend on your own computer. With fake prices (`PRICE_SOURCE=mock`) you don't even need an IOL account.

1. Install the mod: **[installation guide for Windows, macOS and Linux](docs/INSTALL.md)**.
2. Run the backend: **[running the backend locally](docs/LOCAL_BACKEND.md)**.
3. Point the game at it: copy [`release/config/iolcraft.properties.example`](release/config/iolcraft.properties.example)
   into your Minecraft `config/iolcraft.properties` and set your access key.

## How it works

```
Minecraft + IOL Craft mod  ──▶  our backend (Python, on Render)  ──▶  IOL's MCP (simulator)
                                                                  └─▶  Gemini (villager reasons)
```

- **The mod** (`mod/`) builds the buildings, the menus, the villager offers and the certificates. It's a
  single Fabric jar for Minecraft 26.4.
- **The backend** (`backend/`) talks to IOL through its official MCP. It gets prices, checks every order
  with IOL and places it in the simulator.
- **The AI never decides prices or amounts.** The backend calculates them from IOL's quotes and keeps
  every villager offer close to the market price. Gemini only writes the one-line reason you read on
  each offer.

## Safety limits

- Orders only go to the **simulator**, and the account is checked before each one.
- There's a maximum per order and per player per day, plus a global daily limit.
- Every purchase needs a confirmation click in a menu.
- The IOL login lives only on the server. It's never in the game or in this repo.
- The server requires the access key and limits how many requests each player can send.

## Good to know

- **In creative mode, left-clicking breaks blocks instantly.** Use **right-click** on the Terminal. If you
  break it, the spawn building puts it back within 10 seconds, or you can type `/give @s minecraft:lodestone`
  and place it yourself.
- The Bonar 2030 bond (AL30) asks for a sworn declaration (DDJJ) in IOL before it can be bought, so
  buying it from the game shows a message instead. Shares and CEDEARs work normally.

## Run your own server

To run the backend on your own computer, see **[Running the backend locally](docs/LOCAL_BACKEND.md)**.

<details>
<summary>Deploying your own copy on Render</summary>

The backend runs as a free Render web service, and players only install the mod.

1. **Only one server can use an IOL login at a time.** IOL changes the login token every time it renews
   it, so two servers sharing one login log each other out. Stop any local backend first.
2. In Render, choose **New → Blueprint** and pick this repo. It reads `render.yaml`.
3. When asked, paste these values from your `backend/.env`: `GEMINI_API_KEY`, `IOL_MCP_CLIENT_ID`,
   `IOL_MCP_ACCESS_TOKEN`, `IOL_MCP_REFRESH_TOKEN` and `IOLCRAFT_ACCESS_KEY`.
4. Create a Render API key (Account settings → API keys) and set it as `RENDER_API_KEY`. After the first
   deploy, copy the service id (`srv-...`, it's in the service URL) into `RENDER_SERVICE_ID` and deploy
   again. With both set, the server saves each renewed IOL token, so the login survives restarts.
5. Open `https://<your-service>.onrender.com/ping`. It should show `{"ok":true}`.
6. Players point the mod at it in `config/iolcraft.properties`:
   ```
   backend_url=https://<your-service>.onrender.com
   access_key=<your IOLCRAFT_ACCESS_KEY>
   ```

All settings and their defaults (emerald value, limits, fake prices for testing, Gemini budget) are listed
in [`.env.example`](.env.example).
</details>

## What's in this repo

| Folder | What's inside |
|---|---|
| [`release/`](release/) | **What players install:** the mod and the Fabric profile |
| [`mod/`](mod/) | The mod's source code (Java). `mod/build.sh` builds it |
| [`backend/`](backend/) | The server: IOL connection, orders, villager offers |
| [`docs/`](docs/) | Install guides, the original idea (in Spanish) and the trailer |
| [`trailer/`](trailer/) | How the trailer was made: scenes, voice-over and music generated in code |

## A few choices we made

- **Minecraft 26.4 with a single jar and no extra libraries**, so installing is just copying two folders.
- **Buildings are placed by the mod** next to village bells and near spawn, instead of being part of world
  generation. It was faster to build and safe for existing worlds.
- **Everything happens in Minecraft's own menus and trade windows**, with no chat commands, so it feels
  like part of the game.
- **Gemini** writes the villagers' reasons because that's the AI key the team had. The backend could use
  any model.

## Team

<p align="center"><img src="docs/img/latverians-logo.jpg" width="480" alt="Latverians"></p>

**Latverians**
- Julian Stiefkens ([@juop12](https://github.com/juop12))
- [@fransetti](https://github.com/fransetti)
- [@Fjmoya-uba](https://github.com/Fjmoya-uba)

*Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft. Not financial advice.*
