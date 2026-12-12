# IOL Craft: invest with IOL from Minecraft

<p align="center"><img src="docs/img/iolcraft-logo.jpg" width="360" alt="IOL Craft logo"></p>

Hackathon project for **HackaIOL 2026** (ITBA × IOL Inversiones) by team **Latverians**.

## 🎬 Trailer

<p align="center">
  <a href="docs/trailer/IOL_Craft_Trailer_HackaIOL_2026.mp4">
    <img src="docs/trailer/poster.jpg" width="720" alt="IOL Craft trailer: click to watch">
  </a>
  <br>
  <b><a href="docs/trailer/IOL_Craft_Trailer_HackaIOL_2026.mp4">▶ Watch the trailer (58 s)</a></b>
</p>

Trailer source (scenes, voice-over, music synthesized in code): [`trailer/`](trailer/).

Every village has an **Edificio IOL**. At its **Terminal** you buy and sell at market price; its
**villagers are AI agents** that publish limit-order offers on signs over their heads. Everything goes
through the **IOL MCP** against the hackathon **simulator** account. Emeralds are pesos
(1 emerald = $1,000 by default), and every investment comes back as a **Certificate** item.
Full spec (Spanish): [`docs/idea.md`](docs/idea.md).

> Simulator only: no real money moves. Offers show a reason but are not financial advice.

## How it works
```
Minecraft + IOL Craft mod ──HTTP + access key──▶ backend (Render or local) ──▶ IOL MCP (simulator)
   (vanilla menus, no chat)                         Python / FastAPI          └▶ Gemini (offer reasons)
```
- **Mod** (`mod/`, Fabric, single jar): builds one Edificio IOL next to the bell of each world-generated
  village, the Terminal (lodestone) menus, villager offer screens, Certificates, the Bóveda lever and the
  Latverians monument at spawn.
- **Backend** (`backend/`): fetches quotes from the MCP, decides every price server-side, validates each
  order with IOL and (in simulator mode) places it. Gemini only writes the one-line reason of each offer.

## Try it
- **Play (Windows, macOS, Linux):** [`docs/INSTALL.md`](docs/INSTALL.md). Uses the deployed backend
  (`https://iolcraft-backend.onrender.com`, the mod's default); you only need Minecraft, the mod from
  [`release/`](release/) and the access key the team gives you privately.
- **Run the backend yourself:** [`docs/LOCAL_BACKEND.md`](docs/LOCAL_BACKEND.md) (uv, `.env`, IOL login,
  mock mode, `backend_url=http://localhost:8000`).

## Deploy on Render (so judges can play on their own laptops)
The backend runs as a free Render web service; each judge only installs the mod.
1. **Stop the backend on the Mac first.** IOL rotates the refresh token on every refresh, so two
   backends sharing one login would log each other out.
2. Render dashboard → **New → Blueprint** → pick this repo (it reads `render.yaml`).
3. Paste the secrets from `backend/.env` when asked: `GEMINI_API_KEY`, `IOL_MCP_CLIENT_ID`,
   `IOL_MCP_ACCESS_TOKEN`, `IOL_MCP_REFRESH_TOKEN`, `IOLCRAFT_ACCESS_KEY`.
4. Create a Render API key (Account settings → API keys) and set it as `RENDER_API_KEY`.
   After the first deploy, copy the service id (`srv-...`, in the service URL) into `RENDER_SERVICE_ID`
   and redeploy. With both set, every rotated IOL token is saved back to the service's env vars and
   read again on boot, so the login survives the free tier's sleep/restart.
5. Check `https://<service>.onrender.com/ping` returns `{"ok":true}`.
6. Each judge's `config/iolcraft.properties` (in the `.minecraft` folder):
   ```
   backend_url=https://<service>.onrender.com
   access_key=<IOLCRAFT_ACCESS_KEY>
   ```
   Share the access key privately (not in the repo).

On Render the orders mode is fixed by `ORDERS_MODE` (simulator); the vault lever cannot change it.
The free instance sleeps after ~15 min idle: the first request after that takes ~50 s.

## Demo script
1. New world: the **Latverians monument** is near spawn. Walk into a village and wait ~10 s for the Edificio IOL.
2. **Terminal** (lodestone): CEDEARs/acciones/bonos → **GGAL** → buy ×1 → confirm → Certificate in inventory,
   emeralds deducted (order number from the simulator).
3. **Herrero** (armorer): sign "Vendo YPF a N esmeraldas" → right-click → offer vs Terminal price, reason,
   expiry → accept → limit order + Certificate.
4. **Clérigo**: its sign gives portfolio advice; **nitwit** shouts yesterday's hype (what not to do).
5. **Bóveda** (trapdoor behind the Terminal): lever = orders mode, lamps on = SIMULADOR, off = DEMO (world owner only).

## Safety
- **Simulator only.** Before every order the backend checks the account still looks like the simulator
  (exactly the 10,000 USD seed, only demo instruments); otherwise nothing is sent.
- Every price, total and cap is computed server-side from IOL quotes: per-order (`MAX_ORDER_ARS`) and
  per-player-per-day (`MAX_DAILY_ARS`) caps; offers within `OFFER_MAX_PCT` of market. Every order needs a menu confirmation.
- IOL credentials only live in `backend/.env`, never in the game or git.
- Backend binds to localhost, requires `IOLCRAFT_ACCESS_KEY`, rate-limits requests; the orders mode can only be
  changed from the backend's own machine.
- Gemini budget (`GEMINI_MAX_PER_MIN` / `GEMINI_MAX_PER_DAY`) under the free tier; over budget → template reasons.

## Configuration
All knobs with defaults are in [`.env.example`](.env.example): emerald rate, offer price limit, caps per order and
per day, orders mode, price source (IOL or mock), Gemini model and budget.

## Decisions we made
- **Minecraft 26.4 + Fabric Loader, single jar, no Fabric API** instead of 1.21.1: judges install by copying two folders.
- **Gemini instead of the Claude API**: that is the key the team had; the agent backend is model-agnostic.
- **Buildings are placed by code next to village bells** (only world-generated villages, only on natural ground)
  instead of a worldgen jigsaw structure: faster to build and safe for existing worlds.
- **Offers are shown on the villager's name tag**, the vanilla "sign over the head".
- **Limit orders use IOL's default expiry**; in-game offers expire after 10 minutes.
- Market buys are sent by amount (IOL requires it); villagers only offer to buy assets you already hold.

## Pending
- Pending-order tracking with automatic delivery/refund when a limit order fills or expires.
- Stop loss / take profit from the Terminal; FCI and the farmer villager; progression levels.
- Bóveda as portfolio/pending-orders view and recovery of lost Certificates; Certificate drop protection.
- Live quote board (Pizarra) on the facade.

## Repo layout
| Path | What |
|---|---|
| `release/` | **What you install:** the compiled mod and the Fabric launcher profile |
| `mod/` | Fabric mod source (Java, Minecraft 26.4); `mod/build.sh` builds and copies the jar to `release/mods/` |
| `backend/` | Python backend: IOL MCP client, market/orders, villager agents |
| `docs/` | Spec and the hackathon opening slides |

## Team

<p align="center"><img src="docs/img/latverians-logo.jpg" width="480" alt="Latverians"></p>
: Latverians
- Julian Stiefkens ([@juop12](https://github.com/juop12))
- [@fransetti](https://github.com/fransetti)
- [@Fjmoya-uba](https://github.com/Fjmoya-uba)

*Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft. Not financial advice.*
