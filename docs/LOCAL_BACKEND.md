# Running the backend locally

Our hosted server on Render was turned off after HackaIOL 2026, so this is now the way to play: run the
server on your own computer. The Minecraft side is
the same as in the [installation guide](INSTALL.md). Only one line of the config changes.

## 1. Install uv

uv installs Python and the server's dependencies for you.

- **macOS / Linux:** `curl -LsSf https://astral.sh/uv/install.sh | sh`
- **Windows (PowerShell):** `irm https://astral.sh/uv/install.ps1 | iex`

Close the terminal and open a new one afterwards.

## 2. Download the code

```bash
git clone https://github.com/juop12/iolcraft
cd iolcraft/backend
uv sync                        # installs Python and everything the server needs
cp ../.env.example .env        # on Windows: copy ..\.env.example .env
```

## 3. Fill in `backend/.env`

This file holds your secrets. **Never commit it or paste its contents anywhere public.**

The settings that matter most:

| Setting | What to put |
|---|---|
| `IOLCRAFT_ACCESS_KEY` | Any long random password. You can generate one with `uv run python -c "import secrets; print(secrets.token_urlsafe(32))"` |
| `PRICE_SOURCE` | `iol` to use real IOL prices, or `mock` for fake prices with no IOL connection at all |
| `ORDERS_MODE` | `simulator` to send orders to IOL's simulator, or `off` to only check them without sending |
| `GEMINI_API_KEY` | Optional. Without it, villagers use ready-made reasons instead of AI ones |

Every other setting (limits, emerald value, AI budget) is explained in `.env.example`.

## 4. Log in to IOL

Skip this step if you chose `PRICE_SOURCE=mock`: the game works fine with fake prices.

```bash
uv run python iol_login.py
```

Your browser opens. Log in with the **hackathon simulator** account and accept. The script saves the login
into `backend/.env` by itself.

Two things to watch out for:

- **Close `.env` in your editor before you log in.** If the editor still has the old version open and you
  save it later, it overwrites the new login and the server stops connecting.
- **Only one server per login.** IOL changes the login token every time it renews it, so if your local
  server and the Render one share a login, they keep logging each other out. While you run locally, set
  Render to `PRICE_SOURCE=mock` or stop it.

## 5. Start the server

```bash
uv run uvicorn app:app --host 127.0.0.1 --port 8000
```

Leave this window open while you play. To check it's working, open <http://127.0.0.1:8000/ping>. It should
show `{"ok":true}`.

## 6. Point the game at it

In your Minecraft folder, edit `config/iolcraft.properties`:

```
backend_url=http://localhost:8000
access_key=the same value as IOLCRAFT_ACCESS_KEY in backend/.env
```

A commented example of this file is in
[`release/config/iolcraft.properties.example`](../release/config/iolcraft.properties.example).

Restart the game. If something fails, the errors show up in the server window and in
`logs/latest.log` inside your Minecraft folder.

## Good to know

- The server only listens on your own computer (`127.0.0.1`), so nobody else on the network can use it.
- The lever in the Bóveda switches between "only check orders" and "send to the simulator". It only works
  with a local server. On Render, the mode is fixed by `ORDERS_MODE`.
- To put your own copy online, see "Deploying your own copy on Render" in the [README](../README.md).
