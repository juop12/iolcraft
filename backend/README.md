# IOL Craft backend

FastAPI service the mod talks to over HTTP (127.0.0.1:8000). It reads quotes and places orders through the
IOL MCP (`https://mcp.invertironline.com`) on the team's **simulator** account; Gemini writes the villagers'
offer reasons.

- `iol.py`: MCP client (OAuth tokens from `.env`, automatic refresh). `iol_login.py`: one-time login.
- `market.py`: demo instruments, quotes (or mock prices), caps, order validation/placement, real-account tripwire.
- `agents.py`: villager offers (herrero, cartógrafo, bibliotecario), cleric advice, nitwit hype.
- `app.py`: endpoints `/health`, `/instruments`, `/terminal/order`, `/offer`, `/offer/accept`, `/mode`.

Run: `uv sync && uv run uvicorn app:app --host 127.0.0.1 --port 8000`.
Config and secrets: `backend/.env` (gitignored); every variable and its default is in `../.env.example`.
Test mode without IOL: `PRICE_SOURCE=mock`.
