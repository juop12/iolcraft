# Mod ↔ backend HTTP contract (v3: Terminal, villager offers, order tracking, Bóveda, SL/TP, FCI)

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

## Changes in v3 to /terminal/order and /offer/accept responses
Both now also return `"order_id": str` and `"pending": bool`.
- `pending: false` (market orders, FCI subscriptions): delivered now, as before (`certificate` / `emeralds_delta`).
- `pending: true` (villager limit orders): **nothing is delivered yet**. `certificate` is `null`;
  `emeralds_delta` is the **reservation** (buy: negative, take the emeralds now; sell: `0`, the mod reserves
  (takes) the certificate). Also `expires_in_s`. Delivery/refund happens through `/orders/settle`.

## GET /orders?player=<name>
`{"orders": [{id, player, symbol, name, instrument_type, side, quantity, price_ars, total_ars,
kind: market|limit|stop_loss|take_profit, villager_id|null, status: pending|executed|cancelled|expired,
delivered: bool, created_at, expires_at|null, expires_in_s|null}]}` (newest first, max 30).
Pending statuses are refreshed on each call (IOL `get_order_status` in simulator mode; in DEMO/MOCK
limit orders are simulated: they fill when the market crosses the limit or after `DEMO_FILL_AFTER_S`
seconds, default 60, else expire at `expires_at` = end of day unless IOL returned a validity).

## POST /orders/cancel  `{"player", "order_id"}`
Only the player's own **pending** orders. Limit orders → IOL `cancel_order`; stop loss / take profit →
`delete_stop_loss_or_take_profit`. → `{"ok", "reply"}`. After a successful cancel of a limit order,
call `/orders/settle` to get the refund.

## POST /orders/settle  `{"player", "order_id"}`
Single-shot (server lock; never delivers twice). Poll it for each pending order (e.g. every 10–20 s while
the player is online), and once after a cancel.
- executed, buy → `{"ok": true, "action": "certificate", "certificate": {...}, "emeralds_delta": 0}`
- executed, sell → `{"ok": true, "action": "emeralds", "emeralds_delta": +N}`
- cancelled/expired → `{"ok": true, "action": "refund", "emeralds_delta": +N (buy) | 0 (sell),
  "certificate_back": true (sell) | false}`
- otherwise (still pending, already delivered, not yours, SL/TP) → `{"ok": false, "reply"}`
Inventory full: the mod keeps what arrives in the Bóveda.

## GET /portfolio?player=<name>
`{"cash_ars": float|null, "positions": [{symbol, name, instrument_type, quantity, value_ars, value_emeralds}],
"pending": [orders with status pending]}`. Simulator mode: IOL `get_portfolio` + `get_balance` (the team's
single simulator account). DEMO/MOCK: built from this player's executed orders, cash = `MOCK_CASH_ARS`
(10,000,000) minus net spent.

## POST /terminal/protect  `{"player", "symbol", "kind": "stop_loss"|"take_profit", "trigger_price_ars", "quantity"}`
Stop loss: trigger below market and ≥ 70% of it. Take profit: above market and ≤ 130%. Per-order cap
applies. Simulator: real-account tripwire, then IOL `create_stop_loss_or_take_profit` (asset must be in the
portfolio). DEMO/MOCK: recorded only. → `{"ok", "reply", "order_id"}`; listed in `/orders` as
kind `stop_loss`/`take_profit`, cancellable, never settled (nothing is reserved).

## Farmer = FCI (mutual fund)
`GET /offer?profession=farmer` → a normal offer with `"instrument_type": "fci"`, `"fci": true`,
`"amount_ars"`, `"side": "sell"` (villager side, like every offer: the **player buys**), `quantity: 1`,
`offer_price_ars == market_price_ars == amount_ars` (default `FCI_OFFER_ARS` 10,000). Fund: `PRCPPEB`
(Premier Renta Corto Plazo En Pesos). `/offer/accept` subscribes (IOL `validate_fci_subscription` →
`subscribe_fci` in simulator mode); not pending, certificate type `fci`.
`/instruments` lists the FCI only when IOL returns a quote for it (MOCK always does).

## GET /health
→ `{ "ok": true, "iol_connected": true, "orders_mode": "off" }`

## Certificate item (mod)
A `minecraft:paper` with custom name `Certificado <TIPO> <SYMBOL> ×<qty>` and lore lines (type, quantity, price, order number, status), plus a custom-data tag holding `symbol` and `quantity` so sells can find it. Name colors: white = acción, gold = CEDEAR, aqua = bono, green = FCI.
