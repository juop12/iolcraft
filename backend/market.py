import asyncio
"""Demo instruments, quotes (server-side, trusted) and the order gate."""
import datetime as dt
import json
import math
import random
import time

import iol

CACHE_S = 120

INSTRUMENTS = [
    {"symbol": "AAPL", "name": "Apple", "instrument_type": "cedear", "market": "BCBA"},
    {"symbol": "MSFT", "name": "Microsoft", "instrument_type": "cedear", "market": "BCBA"},
    {"symbol": "TSLA", "name": "Tesla", "instrument_type": "cedear", "market": "BCBA"},
    {"symbol": "GGAL", "name": "Grupo Galicia", "instrument_type": "accion", "market": "BCBA"},
    {"symbol": "YPFD", "name": "YPF", "instrument_type": "accion", "market": "BCBA"},
    {"symbol": "AL30", "name": "Bonar 2030", "instrument_type": "bono", "market": "BCBA"},
]
BY_SYMBOL = {i["symbol"]: i for i in INSTRUMENTS}

_cache: dict[str, tuple[float, dict]] = {}


def ars_per_emerald() -> float:
    try:
        return float(iol._env("ARS_PER_EMERALD") or 1000) or 1000.0
    except ValueError:
        return 1000.0


def emeralds(ars: float) -> int:
    return max(1, math.ceil(ars / ars_per_emerald()))


# ---- Price source: real IOL MCP (default) or MOCK test mode ------------------------------------
# PRICE_SOURCE=mock: fake but plausible prices and MOCK certificates, no IOL call at all, so the mod
# still works if the MCP is down. Never sends orders anywhere.
MOCK_BASE = {"AAPL": 29800.0, "MSFT": 26500.0, "TSLA": 40000.0, "GGAL": 5100.0, "YPFD": 5750.0, "AL30": 89000.0}


def price_source() -> str:
    return "mock" if (iol._env("PRICE_SOURCE") or "iol").strip().lower() == "mock" else "iol"


def _mock_quote(symbol: str) -> dict:
    inst = BY_SYMBOL[symbol]
    base = MOCK_BASE[symbol]
    # Deterministic-ish random walk: stable within a 2-minute bucket, drifts slowly over the day.
    bucket = int(time.time() // CACHE_S)
    rnd = random.Random(f"{symbol}-{bucket // 30}")
    day = rnd.uniform(-3.0, 3.0)
    wobble = random.Random(f"{symbol}-{bucket}").uniform(-0.4, 0.4)
    price = round(base * (1 + (day + wobble) / 100), 2)
    return {**inst, "price_ars": price, "units_per_lot": 1, "price_emeralds": emeralds(price),
            "day_change_pct": round(day + wobble, 2), "high_52w": round(base * 1.35, 2),
            "low_52w": round(base * 0.7, 2), "source": "mock"}


async def portfolio() -> dict:
    """Player's IOL portfolio (empty in mock mode)."""
    if price_source() == "mock":
        return {"positions": []}
    return await iol.call("get_portfolio", {})


# ---- Daily cap per player (MAX_DAILY_ARS) ---------------------------------------------------------
DAILY_FILE = iol.ENV_FILE.with_name(".daily_spend.json")


_CAP_LOCK = asyncio.Lock()


def _daily_load() -> dict:
    today = time.strftime("%Y-%m-%d")
    try:
        d = json.loads(DAILY_FILE.read_text())
    except (OSError, ValueError):
        d = {}
    return d if d.get("date") == today else {"date": today, "players": {}}


def daily_used(player: str) -> float:
    return float(_daily_load()["players"].get(player, 0.0))


def _daily_add(player: str, ars: float) -> None:
    d = _daily_load()
    d["players"][player] = round(float(d["players"].get(player, 0.0)) + ars, 2)
    DAILY_FILE.write_text(json.dumps(d))


def _num(x):
    if isinstance(x, dict):
        x = x.get("value")
    try:
        return float(x)
    except (TypeError, ValueError):
        return None


def _range_52w(hist) -> tuple[float | None, float | None]:
    """Find max/min in whatever list of daily rows get_price_history returns."""
    rows = hist
    if isinstance(hist, dict):
        rows = next((v for v in hist.values() if isinstance(v, list)), [])
    highs, lows = [], []
    for r in rows if isinstance(rows, list) else []:
        if not isinstance(r, dict):
            continue
        hi = next((_num(r[k]) for k in ("maximum", "max", "high", "maximo") if k in r), None)
        lo = next((_num(r[k]) for k in ("minimum", "min", "low", "minimo") if k in r), None)
        close = next((_num(r[k]) for k in ("close", "closing_price", "last_price", "lot_price", "price") if k in r), None)
        if hi or close:
            highs.append(hi or close)
        if lo or close:
            lows.append(lo or close)
    return (max(highs) if highs else None, min(lows) if lows else None)


async def quote(symbol: str) -> dict:
    """Trusted market data for one demo instrument (cached CACHE_S seconds)."""
    if price_source() == "mock":
        return _mock_quote(symbol)
    inst = BY_SYMBOL[symbol]
    hit = _cache.get(symbol)
    if hit and time.time() - hit[0] < CACHE_S:
        return hit[1]
    q = await iol.call("get_asset_quote", {"symbol": symbol, "market": inst["market"], "term": "t1"})
    trade = q.get("trade", {}) if isinstance(q, dict) else {}
    price = _num(trade.get("lot_price"))
    units = int(_num(trade.get("units_per_lot")) or 1)
    hi = lo = None
    try:
        today = dt.date.today()
        hist = await iol.call("get_price_history", {"symbol": symbol, "market": inst["market"],
                                                    "from_date": str(today - dt.timedelta(days=365)),
                                                    "to_date": str(today)})
        hi, lo = _range_52w(hist)
    except Exception:  # noqa: BLE001 - 52w range is nice-to-have
        pass
    data = {**inst, "price_ars": price, "units_per_lot": units,
            "price_emeralds": emeralds(price) if price else None,
            "day_change_pct": _num(trade.get("variation")), "high_52w": hi, "low_52w": lo}
    _cache[symbol] = (time.time(), data)
    return data


async def place(player: str, symbol: str, side: str, lots: int, order_type: str, limit_price: float | None,
                rationale: str) -> dict:
    """Validate with IOL and (only if ORDERS_MODE=simulator) place. All amounts server-side."""
    if symbol not in BY_SYMBOL or side not in ("buy", "sell") or not 1 <= lots <= 50:
        return {"ok": False, "reply": "Operación inválida.", "emeralds_delta": 0, "certificate": None}
    q = await quote(symbol)
    price = limit_price if order_type == "limit" else q["price_ars"]
    if not price:
        return {"ok": False, "reply": "No hay precio para ese activo ahora.", "emeralds_delta": 0, "certificate": None}
    total = price * lots
    max_ars = float(iol._env("MAX_ORDER_ARS") or 100000)
    if total > max_ars:
        return {"ok": False, "reply": f"Supera el tope por operación ({max_ars:,.0f} pesos).", "emeralds_delta": 0,
                "certificate": None}
    if price_source() == "mock" and side == "sell":
        return {"ok": False, "reply": "En modo prueba solo se puede comprar.", "emeralds_delta": 0, "certificate": None}
    # Reserve the amount atomically (per player AND global cap), released if the order fails.
    async with _CAP_LOCK:
        max_day = float(iol._env("MAX_DAILY_ARS") or 500000)
        max_all = float(iol._env("MAX_GLOBAL_DAILY_ARS") or 2000000)
        used, used_all = daily_used(player), daily_used("*")
        if used + total > max_day or used_all + total > max_all:
            return {"ok": False, "reply": f"Supera el tope diario ({max_day:,.0f} pesos por jugador). Volvé mañana.",
                    "emeralds_delta": 0, "certificate": None}
        _daily_add(player, total)
        _daily_add("*", total)
    ok = False
    try:
        out = await _place_inner(player, symbol, side, lots, order_type, price, total, q)
        ok = bool(out.get("ok"))
        return out
    finally:
        if not ok:
            async with _CAP_LOCK:
                _daily_add(player, -total)
                _daily_add("*", -total)


async def _place_inner(player, symbol, side, lots, order_type, price, total, q):
    if price_source() == "mock":
        return _result(player, symbol, side, lots, order_type, price, total, q, "MOCK", "prueba (precios falsos)")
    args = {"asset": symbol, "market": q["market"], "side": side, "type": order_type, "settlement_term": "t1",
            "rationale": rationale[:200] or "unspecified"}
    if order_type == "market" and side == "buy":
        args["amount"] = round(total, 2)          # IOL: market buys go by amount (pesos)
    else:
        args["quantity"] = lots * q["units_per_lot"]
    if order_type == "limit":
        args["limit_price"] = round(price, 2)
    raw = await iol.call("validate_order", args)
    v = raw.get("result", raw) if isinstance(raw, dict) else {}
    if not (isinstance(v, dict) and (v.get("validation_id") or v.get("status") in ("valid", "ok", "approved")
                                     or v.get("valid") is True)):
        msgs = v.get("messages") if isinstance(v, dict) else None
        msg = "; ".join(m.get("message", "") for m in msgs if isinstance(m, dict)) if msgs else str(raw)[:160]
        return {"ok": False, "reply": f"IOL no validó la orden: {msg}", "emeralds_delta": 0, "certificate": None}

    mode = orders_mode()
    number, status = "DEMO", ("orden límite pendiente (demo)" if order_type == "limit" else "demo (no enviada)")
    if mode == "simulator" and v.get("validation_id"):
        trip = await real_account_tripwire()
        if trip:
            return {"ok": False, "reply": f"Bloqueado por seguridad: {trip}", "emeralds_delta": 0, "certificate": None}
        placed = await iol.call("place_order", {**args, "validation_id": v["validation_id"]})
        if not isinstance(placed, dict) or placed.get("is_error") or placed.get("error"):
            return {"ok": False, "reply": f"IOL rechazó la orden: {str(placed)[:160]}", "emeralds_delta": 0,
                    "certificate": None}
        number = str(placed.get("order_id") or placed.get("order_number") or placed.get("id") or "?")
        status = str(placed.get("status") or "enviada")

    return _result(player, symbol, side, lots, order_type, price, total, q, number, status)


def _result(player: str, symbol: str, side: str, lots: int, order_type: str, price: float, total: float, q: dict,
            number: str, status: str) -> dict:
    em = emeralds(total)
    verb = "Compraste" if side == "buy" else "Vendiste"
    kind = "a mercado" if order_type == "market" else f"con orden límite a {price:,.0f} pesos"
    suffix = {"DEMO": " (DEMO: validada por IOL, no enviada)",
              "MOCK": " (MODO PRUEBA: precios falsos, sin IOL)"}.get(number, f" (orden n° {number})")
    cert = None if side == "sell" else {
        "symbol": symbol, "name": q["name"], "instrument_type": q["instrument_type"], "quantity": lots,
        "price_ars": round(price, 2), "order_number": number, "status": status}
    return {"ok": True, "reply": f"{verb} {lots} {q['name']} {kind}{suffix}.",
            "emeralds_delta": -em if side == "buy" else em, "certificate": cert}


# ---- Orders mode (DEMO "off" vs "simulator") -------------------------------------------------
# Default comes from ORDERS_MODE in .env; the in-game vault lever (operators only) overrides it at
# runtime through POST /mode, stored in .orders_mode (gitignored). The tripwire applies in any mode.
MODE_FILE = iol.ENV_FILE.with_name(".orders_mode")


def orders_mode() -> str:
    try:
        m = MODE_FILE.read_text().strip()
        if m in ("off", "simulator"):
            return m
    except OSError:
        pass
    return iol._env("ORDERS_MODE").lower() or "off"


def set_orders_mode(mode: str) -> str:
    if mode not in ("off", "simulator"):
        raise ValueError("mode must be off or simulator")
    MODE_FILE.write_text(mode)
    return mode


# ---- Real-account tripwire ------------------------------------------------------------------
# The IOL login can reach BOTH the hackathon simulator (seeded with exactly 10,000 USD) and a real
# account. Before EVERY place_order we re-check that the account still looks like the simulator:
#  - the dollar balance is exactly the 10,000 USD seed (IOL Craft only trades in pesos), and
#  - every position in the portfolio is one of the demo instruments IOL Craft trades.
# A real account (other balances, other holdings) fails this and NO order is sent.
SIM_USD_SEED = 10000.0


async def real_account_tripwire() -> str | None:
    """Return a reason to block, or None if the account looks like the simulator."""
    try:
        bal = await iol.call("get_balance", {})
        usd = float(bal["arg_usd"]["totals"]["t0"])
        if abs(usd - SIM_USD_SEED) > 0.01:
            return f"el saldo en dólares ({usd}) no es el del simulador"
        port = await iol.call("get_portfolio", {})
        for p in (port or {}).get("positions", []):
            sym = str((p or {}).get("symbol") or (p or {}).get("asset") or "").upper()
            if sym and sym not in BY_SYMBOL:
                return f"la cartera tiene {sym}, que no es del demo"
    except Exception as e:  # noqa: BLE001 - if we can't check, we don't trade
        return f"no pude verificar la cuenta ({type(e).__name__})"
    return None
