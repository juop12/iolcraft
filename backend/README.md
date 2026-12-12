# IOL Craft backend

Python service the mod talks to over HTTP. Each villager is an AI agent (Gemini) that uses the
tools of the IOL MCP (`https://mcp.invertironline.com`) on the team's **simulator** account.

Status: work in progress (hackathon day).

## Secrets
Put them in `backend/.env` (gitignored); variable names are in `../.env.example`.
Never commit keys or IOL tokens.
