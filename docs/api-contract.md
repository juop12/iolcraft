# Mod ↔ backend HTTP contract (v1)

Base URL: `http://localhost:8000` by default. The mod reads it from `config/iolcraft.properties` (`backend_url=`) in the Minecraft folder.
JSON in, JSON out, UTF-8. Every call can take 5–30 s (agent + IOL MCP), so the mod calls the backend **asynchronously** and never blocks the server thread.

Economy: **1 emerald = 1,000 ARS** (backend constant `ARS_PER_EMERALD`; the mod just shows what the backend returns).

## POST /chat
The player talks to a villager. The backend runs that profession's agent with IOL MCP tools.
```json
{ "player": "Steve", "villager_id": "uuid-of-villager", "profession": "cartographer",
  "message": "Quiero invertir 20 esmeraldas en Apple", "emeralds_in_inventory": 64 }
```
Response:
```json
{ "reply": "Un CEDEAR de Apple (AAPL) cuesta ...",
  "pending_order": null }
```
or, when the agent has a validated order ready for confirmation:
```json
{ "reply": "Te propongo comprar 3 CEDEAR AAPL ... ¿Confirmás?",
  "pending_order": { "order_id": "abc123", "side": "buy", "symbol": "AAPL", "market": "BCBA",
                     "instrument_type": "cedear", "quantity": 3, "price_ars": 6500.0,
                     "total_ars": 19500.0, "emeralds": 20 } }
```
`profession` is the Minecraft id without namespace: `farmer, librarian, armorer|weaponsmith|toolsmith (=blacksmith), cartographer, cleric, nitwit, none`, or anything else.

## POST /confirm
The player accepted the pending order (the mod has already checked that the player has `emeralds` emeralds and takes them only if `ok`).
```json
{ "player": "Steve", "order_id": "abc123" }
```
Response:
```json
{ "ok": true, "reply": "¡Listo! Orden enviada a IOL (n° 12345, estado: pendiente).",
  "certificate": { "symbol": "AAPL", "instrument_type": "cedear", "quantity": 3,
                   "price_ars": 6500.0, "order_number": "12345", "status": "pending" },
  "emeralds_charged": 20 }
```
If `ok` is false: `certificate` is null, `emeralds_charged` is 0, and `reply` explains why.

## POST /cancel
```json
{ "player": "Steve", "order_id": "abc123" }
```
→ `{ "ok": true, "reply": "Operación cancelada." }`

## GET /health
→ `{ "ok": true, "iol_connected": true, "simulator": true }`

## Certificate item (mod side)
A vanilla `minecraft:paper` with a custom name (`Certificado CEDEAR AAPL ×3`) and lore lines (type, quantity, purchase price, order number, status). The name color shows the instrument type: white = acción, gold = CEDEAR, aqua = bono/letra, green = FCI.
