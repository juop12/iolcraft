# IOL Craft: hackathon TODO

Code freeze ~17:00 · demos ~17:30 (2026-12-12). Updated by the team and Claude as we go.

## Done
- [x] Repo `juop12/iolcraft` (public), friends invited with write access
- [x] Slides (without the WiFi page) and idea doc in `docs/`
- [x] Mod builds (Fabric 26.4, single jar) → `release/mods/`; Fabric profile + install guide in `release/`
- [x] Checked the IOL MCP (read-only): seeded simulator balance, 10,000 USD + 10,000,000 ARS

## Now: thinnest end-to-end slice
- [ ] Julian: put `GEMINI_API_KEY` in `backend/.env` (never in chat or git)
- [ ] Julian: confirm in claude.ai that the IOL connector uses the **team simulator** account
- [ ] Backend: install Python deps (needs Julian's OK: fastapi, uvicorn, google-genai, mcp)
- [ ] Backend: `iol_login.py`, one-time IOL OAuth login → token in `backend/.env`. Fallback: `claude -p` runner
- [ ] Backend: `/chat` endpoint, a villager agent (Gemini + IOL MCP tools), read-only first (quotes, portfolio)
- [ ] Backend: simulator guard, refuse orders if the balance doesn't look like the sim account
- [ ] Mod: talk to a villager (chat) → HTTP to backend → reply shown in chat
- [ ] Mod: confirmation sign / prompt → `validate_order` → `place_order` → Certificate item

## Then
- [ ] Villager professions → specialties (cartographer CEDEARs first; then cleric, farmer, librarian, blacksmith, nitwit)
- [ ] IOL building + quote board
- [ ] Deploy backend on Render (free tier) so judges only install the mod
- [ ] README demo steps + backup video
- [ ] Remove skeleton demo features (piston, Chiqui Thanos, corner HUD) or adapt them
- [ ] Julian: commit the final jar in `release/mods/`
