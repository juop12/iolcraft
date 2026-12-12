# Mod ↔ backend HTTP contract (v2: Terminal + villager offers, no chat)

Base URL from `config/iolcraft.properties` (`backend_url=`, default `http://localhost:8000`).
Every request sends the header `X-IOLCraft-Key: <access_key from the same file>`. JSON, UTF-8.
Calls can take 1–20 s, so the mod always calls asynchronously and never blocks the server thread.
**1 emerald = 1,000 ARS.** The backend computes every price, total and emerald amount; the mod only displays and applies them.

## GET /instruments
```json
{ "instruments": [
  { "symbol": "AAPL", "name": "Apple", "instrument_type": "cedear", "market": "BCBA",
    "price_ars": 21350.0, "price_emeralds": 22, "day_change_pct": -0.8,
    "high_52w": 24000.0, "low_52w": 15000.0 } ] }
```
`instrument_type` is one of `accion | cedear | bono | fci`. `price_emeralds` is the price of ONE unit rounded up (minimum 1). Any field except symbol, name and type may be null if IOL has no data.

## POST /terminal/order  (market order)
```json
{ "player": "Steve", "symbol": "AAPL", "side": "buy", "quantity": 1 }
```
→
```json
{ "ok": true, "reply": "Compraste 1 CEDEAR AAPL a mercado (DEMO: validada, no enviada).",
  "emeralds_delta": -22,
  "certificate": { "symbol": "AAPL", "name": "Apple", "instrument_type": "cedear", "quantity": 1,
                   "price_ars": 21350.0, "order_number": "DEMO", "status": "demo (no enviada)" } }
```
- `emeralds_delta`: negative = take from the player (buy); positive = give to the player (sell).
- For `side: "sell"` the mod must first check that the player holds a Certificate of that symbol with quantity ≥ the amount sold, then remove it (or reduce it) on `ok`. `certificate` is null for sells.
- `ok: false` → nothing changes; show `reply`.
- The mod checks the player has enough emeralds **before** calling (price_emeralds × quantity from /instruments) and re-checks `-emeralds_delta` on the response.

## GET /offer?villager_id=<uuid>&profession=<armorer|cartographer|cleric|nitwit|...>
```json
{ "villager_id": "…", "kind": "offer", "side": "sell", "symbol": "YPFD", "name": "YPF",
  "instrument_type": "accion", "quantity": 1,
  "offer_price_ars": 30000.0, "market_price_ars": 31500.0,
  "offer_emeralds": 30, "market_emeralds": 32,
  "expires_in_s": 540, "reason": "YPF está cerca de su máximo de 52 semanas; ofrezco vender un poco más abajo.",
  "sign": "Vendo YPF a 30 esmeraldas" }
```
`side: "sell"` means the **villager sells to the player** (the player buys at the offer price, a limit buy order). `side: "buy"` means the villager buys from the player (the player sells, a limit sell order, and needs the Certificate).
Clerics and nitwits return `"kind": "advice"` with only `villager_id`, `kind`, `sign` (≤ 40 chars) and `reason`. They have no menu action besides reading.
The same offer comes back until it expires. Refresh it about every 20 s to update the countdown.

## POST /offer/accept
```json
{ "player": "Steve", "villager_id": "…" }
```
→ same shape as `/terminal/order` (`ok`, `reply`, `emeralds_delta`, `certificate`). For a limit buy the certificate has `status: "orden límite pendiente (demo)"`.

## GET /health
→ `{ "ok": true, "iol_connected": true, "orders_mode": "off" }`

## Certificate item (mod)
A `minecraft:paper` with custom name `Certificado <TIPO> <SYMBOL> ×<qty>` and lore lines (type, quantity, price, order number, status), plus a custom-data tag holding `symbol` and `quantity` so sells can find it. Name colors: white = acción, gold = CEDEAR, aqua = bono, green = FCI.
