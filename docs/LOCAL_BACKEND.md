# Run the IOL Craft backend locally

By default the mod talks to the deployed backend on Render. Use this guide to run the backend on
your own machine instead (development, or no internet access to Render). The Minecraft side is the
same as in [`INSTALL.md`](INSTALL.md); only the `backend_url` changes.

## 1. Install uv (Python manager)
- **macOS / Linux:** `curl -LsSf https://astral.sh/uv/install.sh | sh`
- **Windows (PowerShell):** `irm https://astral.sh/uv/install.ps1 | iex`

Reopen the terminal afterwards.

## 2. Get the code and dependencies
```bash
git clone https://github.com/juop12/iolcraft
cd iolcraft/backend
uv sync                        # creates backend/.venv with Python and all dependencies
cp ../.env.example .env        # Windows: copy ..\.env.example .env
```

## 3. Fill `backend/.env`
Never commit this file or paste its values anywhere public. The main settings:

| Name | What to put |
|---|---|
| `GEMINI_API_KEY` | your Gemini API key (optional: without it villagers use template reasons) |
| `IOLCRAFT_ACCESS_KEY` | a random secret: `uv run python -c "import secrets; print(secrets.token_urlsafe(32))"` |
| `ORDERS_MODE` | `simulator` (orders go to the IOL simulator) or `off` (validated only, never sent) |
| `PRICE_SOURCE` | `iol` (real IOL MCP) or `mock` (fake prices, no IOL calls at all) |

All other knobs (caps, emerald rate, Gemini budget) are documented with defaults in `.env.example`.

## 4. Log in to IOL (only for `PRICE_SOURCE=iol`)
```bash
uv run python iol_login.py
```
It opens the browser: log in with the **hackathon simulator** IOL account and authorize. It writes
`IOL_MCP_CLIENT_ID`, `IOL_MCP_ACCESS_TOKEN` and `IOL_MCP_REFRESH_TOKEN` into `backend/.env`.

> **Important**
> - **Close `.env` in your editor before logging in.** If the editor still has the old file open and
>   you save it later, it overwrites the new tokens and the login stops working.
> - **One machine per login.** IOL rotates the refresh token on every renewal, so a local backend and
>   the Render backend using the same login log each other out. While you run locally, set Render's
>   `PRICE_SOURCE=mock` (or stop it); to move the login back to Render, copy the three `IOL_MCP_*`
>   values into Render → Environment.

No IOL access? Skip this step and set `PRICE_SOURCE=mock`: the whole game works with fake prices.

## 5. Run it
```bash
uv run uvicorn app:app --host 127.0.0.1 --port 8000
```
Keep this window open while you play. Check <http://127.0.0.1:8000/ping> shows `{"ok":true}`.

## 6. Point the mod at it
In the Minecraft folder, edit `config/iolcraft.properties`:
```
backend_url=http://localhost:8000
access_key=<the same value as IOLCRAFT_ACCESS_KEY in backend/.env>
```
Restart the game. Logs: the backend window and `<minecraft folder>/logs/latest.log`.

## Notes
- The backend only listens on `127.0.0.1`: other machines can't reach it.
- The in-game vault lever (DEMO/SIMULADOR) only works against a local backend; on Render the mode is
  fixed by `ORDERS_MODE`.
- To deploy your own copy on Render, see "Deploy on Render" in the root [`README.md`](../README.md).
