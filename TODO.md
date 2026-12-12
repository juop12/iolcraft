# IOL Craft: hackathon TODO

Code freeze ~17:00 · demos ~17:30 (2026-12-12). Updated by the team and Claude as we go.

## Done
- [x] Repo `juop12/iolcraft` (public), friends invited with write access
- [x] Slides (without the WiFi page) and idea doc in `docs/`
- [x] Mod builds (Fabric 26.4, single jar) → `release/mods/`; Fabric profile + install guide in `release/`
- [x] Checked the IOL MCP (read-only): seeded simulator balance, 10,000 USD + 10,000,000 ARS

## Now: thinnest end-to-end slice
- [x] Julian: put `GEMINI_API_KEY` in `backend/.env` (never in chat or git)
- [x] Organizers confirmed: simulator only. ORDERS_MODE=simulator, tripwire on
- [x] Anti-abuse: access key header (`IOLCRAFT_ACCESS_KEY`), rate limits per IP/player, daily cap, input size limits, API docs off
- [ ] Julian: in-game test of the first simulator order (1 GGAL at the Terminal) and the new hall
- [x] Backend: Python deps in `backend/.venv`
- [x] Backend: `iol_login.py` IOL OAuth login works; backend reaches the IOL MCP alone (42 tools)
- [x] Backend: `/chat` `/confirm` `/cancel` `/health`, one agent per profession (Gemini + IOL tools), written; **untested until GEMINI_API_KEY is set**
- [x] Safety: `ORDERS_MODE=off` by default, so orders are validated but NEVER sent; per-order cap `MAX_ORDER_ARS`; the LLM never gets order tools
- [x] Mod: chat near a villager → backend → reply in chat (builds + loads; in-game round trip untested)
- [x] Mod: CONFIRMAR/CANCELAR → emeralds taken → Certificate item (untested in game)

## Then
- [x] Villager professions → specialties (cartographer CEDEARs first; then cleric, farmer, librarian, blacksmith, nitwit)
- [x] IOL building + quote board (one per generated village)
- [x] Bóveda IOL: secret vault under each hall; operator-only lever switches SIMULADOR/DEMO (backend accepts it only from localhost)
- [ ] Deploy backend on Render (free tier) so judges only install the mod
- [ ] README demo steps + backup video
- [x] Removed skeleton demo features
- [ ] Julian: commit the final jar in `release/mods/`
