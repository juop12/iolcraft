"""Demo instruments, quotes (server-side, trusted), the order gate and the order book."""
import asyncio
import datetime as dt
import json
import math
import random
import time

import iol
import logging
log = logging.getLogger("iolcraft.market")

CACHE_S = 120

INSTRUMENTS = [
    {"symbol": "AAPL", "name": "Apple", "instrument_type": "cedear", "market": "BCBA"},
    {"symbol": "MSFT", "name": "Microsoft", "instrument_type": "cedear", "market": "BCBA"},
    {"symbol": "TSLA", "name": "Tesla", "instrument_type": "cedear", "market": "BCBA"},
    {"symbol": "GGAL", "name": "Grupo Galicia", "instrument_type": "accion", "market": "BCBA"},
    {"symbol": "YPFD", "name": "YPF", "instrument_type": "accion", "market": "BCBA"},
    {"symbol": "AL30", "name": "Bonar 2030", "instrument_type": "bono", "market": "BCBA"},
]
# FCI (mutual fund) for the farmer. Real IOL fund from get_fci_funds: Premier Renta Corto Plazo En Pesos
# (plazo_fijo_pesos, money-market style). Subscriptions go by amount (validate_fci_subscription/subscribe_fci).
FCI_FUNDS = [
    {"symbol": "PRCPPEB", "name": "Premier Renta Corto Plazo", "instrument_type": "fci", "market": "BCBA"},
]
BY_SYMBOL = {i["symbol"]: i for i in INSTRUMENTS + FCI_FUNDS}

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
MOCK_BASE = {"AAPL": 29800.0, "MSFT": 26500.0, "TSLA": 40000.0, "GGAL": 5100.0, "YPFD": 5750.0, "AL30": 89000.0,
             "PRCPPEB": 1500.0}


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
    try:
        q = await iol.call("get_asset_quote", {"symbol": symbol, "market": inst["market"], "term": "t1"})
    except Exception:  # noqa: BLE001
        if inst["instrument_type"] != "fci":
            raise
        q = {}  # funds may have no exchange quote: subscriptions go by amount
    if inst["instrument_type"] == "fci" and not (isinstance(q, dict) and q.get("trade")):
        data = {**inst, "price_ars": None, "units_per_lot": 1, "price_emeralds": None, "day_change_pct": None,
                "high_52w": None, "low_52w": None}
        _cache[symbol] = (time.time(), data)
        return data
    trade = q.get("trade", {}) if isinstance(q, dict) else {}
    if not _num((trade or {}).get("lot_price")) and inst["instrument_type"] != "fci":
        # after hours / weekends the simulator may only quote one settlement term: try t0, then the last close
        log.warning("quote %s t1 without price: %s", symbol, str(q)[:300])
        for term in ("t0", "spot"):
            try:
                q2 = await iol.call("get_asset_quote", {"symbol": symbol, "market": inst["market"], "term": term})
            except Exception as e:  # noqa: BLE001
                log.warning("quote %s %s failed: %s", symbol, term, str(e)[:200])
                continue
            t2 = q2.get("trade", {}) if isinstance(q2, dict) else {}
            if _num((t2 or {}).get("lot_price")):
                q, trade = q2, t2
                break
            log.warning("quote %s %s without price: %s", symbol, term, str(q2)[:300])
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
                rationale: str, villager_id: str | None = None) -> dict:
    """Validate with IOL and (only if ORDERS_MODE=simulator) place. All amounts server-side."""
    if symbol not in BY_SYMBOL or side not in ("buy", "sell") or not 1 <= lots <= 50:
        return {"ok": False, "reply": "Operación inválida.", "emeralds_delta": 0, "certificate": None}
    q = await quote(symbol)
    if q["instrument_type"] == "fci":  # subscriptions go by amount: offer amount, else quote, else FCI_UNIT_ARS
        price = limit_price or q.get("price_ars") or float(iol._env("FCI_UNIT_ARS") or 10000)
    else:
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
    if q["instrument_type"] == "fci":
        if side != "buy":
            return {"ok": False, "reply": "Los fondos solo se suscriben desde acá.", "emeralds_delta": 0,
                    "certificate": None}
        order_type = "subscription"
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
        out = await _place_inner(player, symbol, side, lots, order_type, price, total, q, rationale)
        ok = bool(out.get("ok"))
        number, expires = out.pop("_number", None), out.pop("_expires_at", None)
        if ok:
            out = await _record(player, symbol, side, lots, order_type, price, total, q, number, expires,
                                villager_id, out)
        return out
    finally:
        if not ok:
            async with _CAP_LOCK:
                _daily_add(player, -total)
                _daily_add("*", -total)


async def _place_inner(player, symbol, side, lots, order_type, price, total, q, rationale="unspecified"):
    if price_source() == "mock":
        return _result(player, symbol, side, lots, order_type, price, total, q, "MOCK", "prueba (precios falsos)")
    if order_type == "subscription":
        return await _subscribe_fci(player, symbol, lots, price, total, q, rationale)
    args = {"asset": symbol, "market": q["market"], "side": side, "type": order_type, "settlement_term": "t1",
            "rationale": rationale[:200] or "unspecified"}
    if order_type == "market" and side == "buy":
        # IOL: market buys go by amount (pesos). Add headroom so a small tick up between quote and order
        # still buys every unit, but always less than one extra unit so it never buys more than asked.
        args["amount"] = round(min(total * 1.01, total + price * 0.5), 2)
    else:
        args["quantity"] = lots * q["units_per_lot"]
    if order_type == "limit":
        args["limit_price"] = round(price, 2)
    raw = await iol.call("validate_order", args)
    v = raw.get("result", raw) if isinstance(raw, dict) else {}
    if isinstance(v, dict) and (v.get("status") == "requires_ddjj" or v.get("requires_ddjj")):
        return {"ok": False, "reply": f"IOL pide aceptar una declaración jurada (DDJJ) para operar {symbol}. "
                "Aceptala una vez en tu cuenta de IOL y volvé a intentar; mientras, probá con otro activo.",
                "emeralds_delta": 0, "certificate": None}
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
        pr = placed.get("result", placed) if isinstance(placed.get("result"), dict) else placed
        log.info("place_order response: %s", str(pr)[:400])
        why = _rejection(pr)
        if why is not None:  # never charge emeralds or mint a certificate for an order IOL refused
            return {"ok": False, "reply": f"IOL rechazó la orden: {why}", "emeralds_delta": 0, "certificate": None}
        number = str(pr.get("order_id") or pr.get("order_number") or pr.get("transaction_id") or pr.get("id") or "?")
        status = str(pr.get("status") or "enviada")
        out = _result(player, symbol, side, lots, order_type, price, total, q, number, status)
        out["_expires_at"] = _expiry_from(pr) or _expiry_from(v)
        return out

    out = _result(player, symbol, side, lots, order_type, price, total, q, number, status)
    out["_expires_at"] = _expiry_from(v)
    return out


_REJECTED = ("rejected", "rechazada", "rechazado", "error", "cancelled", "cancelada", "canceled", "failed")


def _rejection(pr: dict) -> str | None:
    """IOL accepted the call but refused the order (e.g. market closed): return its reason, else None."""
    st = str(pr.get("status") or pr.get("estado") or "").lower()
    if not any(w in st for w in _REJECTED):
        return None
    msgs = pr.get("messages") or pr.get("errors")
    if isinstance(msgs, list):
        txt = "; ".join(str(x.get("message", x) if isinstance(x, dict) else x) for x in msgs)
    else:
        txt = str(pr.get("message") or pr.get("reason") or pr.get("detail") or "")
    return txt[:160] or st


async def _subscribe_fci(player, symbol, lots, price, total, q, rationale) -> dict:
    """FCI subscription by amount: validate_fci_subscription -> (simulator only) subscribe_fci."""
    args = {"asset": symbol, "amount": round(total, 2), "rationale": (rationale or "unspecified")[:140]}
    raw = await iol.call("validate_fci_subscription", args)
    v = raw.get("result", raw) if isinstance(raw, dict) else {}
    if not isinstance(v, dict) or not v.get("validation_id"):
        if isinstance(v, dict) and (v.get("confirmation_url") or v.get("requires_ddjj")):
            return {"ok": False, "reply": "Este fondo pide aceptar su reglamento en IOL antes de suscribir.",
                    "emeralds_delta": 0, "certificate": None}
        msgs = v.get("messages") if isinstance(v, dict) else None
        msg = "; ".join(m.get("message", "") for m in msgs if isinstance(m, dict)) if msgs else str(raw)[:160]
        return {"ok": False, "reply": f"IOL no validó la suscripción: {msg}", "emeralds_delta": 0, "certificate": None}
    number, status = "DEMO", "suscripción demo (no enviada)"
    if orders_mode() == "simulator":
        trip = await real_account_tripwire()
        if trip:
            return {"ok": False, "reply": f"Bloqueado por seguridad: {trip}", "emeralds_delta": 0, "certificate": None}
        placed = await iol.call("subscribe_fci", {**args, "validation_id": v["validation_id"]})
        if not isinstance(placed, dict) or placed.get("is_error") or placed.get("error"):
            return {"ok": False, "reply": f"IOL rechazó la suscripción: {str(placed)[:160]}", "emeralds_delta": 0,
                    "certificate": None}
        pr = placed.get("result", placed) if isinstance(placed.get("result"), dict) else placed
        log.info("subscribe_fci response: %s", str(pr)[:400])
        why = _rejection(pr)
        if why is not None:
            return {"ok": False, "reply": f"IOL rechazó la suscripción: {why}", "emeralds_delta": 0, "certificate": None}
        number = str(pr.get("order_id") or pr.get("transaction_id") or pr.get("id") or "?")
        status = str(pr.get("status") or "suscripta")
    return _result(player, symbol, "buy", lots, "subscription", price, total, q, number, status)


def _expiry_from(d) -> float | None:
    """Expiry of an order if IOL returned one (epoch seconds), else None."""
    if not isinstance(d, dict):
        return None
    for k in ("expires_at", "expiration", "valid_until", "validity", "expiration_date"):
        val = d.get(k)
        if isinstance(val, (int, float)) and val > 1e9:
            return float(val)
        if isinstance(val, str):
            try:
                return dt.datetime.fromisoformat(val.replace("Z", "+00:00")).timestamp()
            except ValueError:
                continue
    return None


def _result(player: str, symbol: str, side: str, lots: int, order_type: str, price: float, total: float, q: dict,
            number: str, status: str) -> dict:
    em = emeralds(total)
    verb = "Compraste" if side == "buy" else "Vendiste"
    kind = {"market": "a mercado", "subscription": "(suscripción a fondo)"}.get(
        order_type, f"con orden límite a {price:,.0f} pesos")
    suffix = {"DEMO": " (DEMO: validada por IOL, no enviada)",
              "MOCK": " (MODO PRUEBA: precios falsos, sin IOL)"}.get(number, f" (orden n° {number})")
    cert = None if side == "sell" else {
        "symbol": symbol, "name": q["name"], "instrument_type": q["instrument_type"], "quantity": lots,
        "price_ars": round(price, 2), "order_number": number, "status": status}
    return {"ok": True, "reply": f"{verb} {lots} {q['name']} {kind}{suffix}.",
            "emeralds_delta": -em if side == "buy" else em, "certificate": cert, "_number": number}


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
            raw = (p or {}).get("symbol") or (p or {}).get("asset") or ""
            if isinstance(raw, dict):  # IOL nests the asset: {"SYMBOL": "GGAL", "MARKET": "BCBA", ...}
                raw = raw.get("SYMBOL") or raw.get("symbol") or str(raw)
            sym = str(raw).upper()
            if sym and sym not in BY_SYMBOL:
                return f"la cartera tiene {sym}, que no es del demo"
    except Exception as e:  # noqa: BLE001 - if we can't check, we don't trade
        return f"no pude verificar la cuenta ({type(e).__name__})"
    return None


# ---- Order book (per player, gitignored backend/.orders.json) ------------------------------------
# Every order placed through place()/protect() is recorded. Market orders and FCI subscriptions are
# delivered inline (certificate/emeralds in the same response) and stored as executed+delivered.
# Limit orders are PENDING: the buyer's emeralds (or the seller's certificate) are reserved by the mod;
# /orders/settle delivers exactly once when the order is executed, or refunds when cancelled/expired.
# DEMO/MOCK limit orders are simulated: they fill when the market crosses the limit price, or after
# DEMO_FILL_AFTER_S seconds (default 60) so the demo shows a delivery; otherwise they expire.
ORDERS_FILE = iol.ENV_FILE.with_name(".orders.json")
_ORDERS_LOCK = asyncio.Lock()
FINAL = ("executed", "cancelled", "expired")


def _orders_load() -> dict:
    try:
        d = json.loads(ORDERS_FILE.read_text())
        if isinstance(d, dict) and isinstance(d.get("orders"), list):
            return d
    except (OSError, ValueError):
        pass
    return {"seq": 0, "orders": []}


def _orders_save(d: dict) -> None:
    tmp = ORDERS_FILE.with_suffix(".tmp")
    tmp.write_text(json.dumps(d, ensure_ascii=False))
    tmp.replace(ORDERS_FILE)


def _end_of_day() -> float:
    now = dt.datetime.now()
    return dt.datetime.combine(now.date(), dt.time(23, 59, 59)).timestamp()


def _public_order(o: dict) -> dict:
    out = {k: v for k, v in o.items() if not k.startswith("_")}
    out["expires_in_s"] = max(0, int(o["expires_at"] - time.time())) if o.get("expires_at") else None
    return out


async def _record(player, symbol, side, lots, order_type, price, total, q, number, expires, villager_id, out):
    kind = {"subscription": "market"}.get(order_type, order_type)
    pending = order_type == "limit"
    async with _ORDERS_LOCK:
        d = _orders_load()
        d["seq"] += 1
        if number in (None, "", "?", "DEMO", "MOCK"):
            prefix = number if number in ("DEMO", "MOCK") else "L"
            oid = f"{prefix}-{d['seq']}"
        else:
            oid = str(number)
        rec = {"id": oid, "player": player, "symbol": symbol, "name": q["name"],
               "instrument_type": q["instrument_type"], "side": side, "quantity": lots,
               "price_ars": round(price, 2), "total_ars": round(total, 2), "kind": kind,
               "villager_id": villager_id, "status": "pending" if pending else "executed",
               "delivered": not pending, "created_at": time.time(),
               "expires_at": (expires or _end_of_day()) if pending else None,
               "_iol_id": None if number in (None, "", "?", "DEMO", "MOCK") else str(number),
               "_simulated": number in ("DEMO", "MOCK"),
               "_emeralds": emeralds(total), "_certificate": out.get("certificate") or {
                   "symbol": symbol, "name": q["name"], "instrument_type": q["instrument_type"], "quantity": lots,
                   "price_ars": round(price, 2), "order_number": oid, "status": "ejecutada"}}
        d["orders"].append(rec)
        _orders_save(d)
    out["order_id"] = oid
    out["pending"] = pending
    if pending:
        # nothing is delivered yet: buyer's emeralds are reserved now, seller's certificate is reserved by the mod
        out["certificate"] = None
        out["emeralds_delta"] = -rec["_emeralds"] if side == "buy" else 0
        out["expires_in_s"] = max(0, int(rec["expires_at"] - time.time()))
        out["reply"] = (f"Orden límite enviada: {'comprás' if side == 'buy' else 'vendés'} {lots} {q['name']} a "
                        f"{price:,.0f} pesos. Queda pendiente; puede no ejecutarse.")
    return out


def _map_status(raw) -> str | None:
    """IOL order status text -> pending|executed|cancelled|expired (None if unknown)."""
    r = raw.get("result", raw) if isinstance(raw, dict) else raw
    st = r.get("status") or r.get("estado") or r.get("state") if isinstance(r, dict) else r
    t = str(st or "").lower()
    if not t:
        return None
    if any(w in t for w in ("terminad", "ejecutad", "executed", "filled", "complet")):
        return "executed"
    if any(w in t for w in ("cancel", "rechaz", "reject")):
        return "cancelled"
    if any(w in t for w in ("venc", "expir")):
        return "expired"
    return "pending"


async def _refresh(o: dict) -> None:
    """Update one pending order's status (caller holds _ORDERS_LOCK and saves)."""
    if o["status"] != "pending" or o["kind"] in ("stop_loss", "take_profit"):
        return
    now = time.time()
    if o.get("_simulated"):
        crossed = False
        try:
            mkt = (await quote(o["symbol"])).get("price_ars")
            if mkt:
                crossed = mkt <= o["price_ars"] if o["side"] == "buy" else mkt >= o["price_ars"]
        except Exception:  # noqa: BLE001
            pass
        fill_after = float(iol._env("DEMO_FILL_AFTER_S") or 60)
        if crossed or (fill_after > 0 and now - o["created_at"] >= fill_after):
            o["status"] = "executed"
        elif o.get("expires_at") and now >= o["expires_at"]:
            o["status"] = "expired"
        return
    if o.get("_iol_id") and str(o["_iol_id"]).isdigit():
        try:
            st = _map_status(await iol.call("get_order_status", {"order_id": int(o["_iol_id"])}))
            if st:
                o["status"] = st
        except Exception:  # noqa: BLE001 - keep the last known status
            pass
    if o["status"] == "pending" and o.get("expires_at") and now >= o["expires_at"]:
        o["status"] = "expired"


async def list_orders(player: str) -> list[dict]:
    async with _ORDERS_LOCK:
        d = _orders_load()
        mine = [o for o in d["orders"] if o["player"] == player]
        for o in mine:
            await _refresh(o)
        _orders_save(d)
        return [_public_order(o) for o in sorted(mine, key=lambda o: o["created_at"], reverse=True)[:30]]


async def cancel(player: str, order_id: str) -> dict:
    async with _ORDERS_LOCK:
        d = _orders_load()
        o = next((o for o in d["orders"] if o["id"] == order_id and o["player"] == player), None)
        if not o:
            return {"ok": False, "reply": "No encontré esa orden."}
        await _refresh(o)
        if o["status"] != "pending":
            _orders_save(d)
            return {"ok": False, "reply": f"La orden ya está {o['status']}."}
        if o.get("_iol_id") and not o.get("_simulated"):
            if not str(o["_iol_id"]).isdigit():
                return {"ok": False, "reply": "No puedo cancelar esa orden en IOL."}
            if o["kind"] in ("stop_loss", "take_profit"):
                res = await iol.call("delete_stop_loss_or_take_profit",
                                     {"alert_id": str(o["_iol_id"]), "rationale": "Cancelada desde Minecraft"})
            else:
                res = await iol.call("cancel_order", {"order_id": int(o["_iol_id"]),
                                                      "rationale": "Cancelada desde Minecraft"})
            if not isinstance(res, dict) or res.get("is_error") or res.get("error"):
                return {"ok": False, "reply": f"IOL no canceló la orden: {str(res)[:160]}"}
        o["status"] = "cancelled"
        if o["kind"] in ("stop_loss", "take_profit"):
            o["delivered"] = True  # nothing was reserved
        _orders_save(d)
    return {"ok": True, "reply": f"Cancelaste la orden {order_id}. Pedí la devolución en la Bóveda o al aldeano."}


async def settle(player: str, order_id: str) -> dict:
    """Deliver exactly once: certificate/emeralds when executed, refund when cancelled/expired."""
    async with _ORDERS_LOCK:
        d = _orders_load()
        o = next((o for o in d["orders"] if o["id"] == order_id and o["player"] == player), None)
        if not o or o["delivered"] or o["kind"] in ("stop_loss", "take_profit"):
            return {"ok": False, "reply": "Nada para entregar.", "emeralds_delta": 0, "certificate": None}
        await _refresh(o)
        if o["status"] == "executed":
            o["delivered"] = True
            if o["side"] == "buy":
                out = {"ok": True, "action": "certificate", "emeralds_delta": 0,
                       "certificate": {**o["_certificate"], "order_number": o["id"], "status": "ejecutada"},
                       "reply": f"Se ejecutó tu orden: recibiste {o['quantity']} {o['name']}."}
            else:
                out = {"ok": True, "action": "emeralds", "emeralds_delta": o["_emeralds"], "certificate": None,
                       "reply": f"Se ejecutó tu venta de {o['quantity']} {o['name']}: recibiste {o['_emeralds']} esmeraldas."}
        elif o["status"] in ("cancelled", "expired"):
            o["delivered"] = True
            out = {"ok": True, "action": "refund", "certificate": None,
                   "emeralds_delta": o["_emeralds"] if o["side"] == "buy" else 0,
                   "certificate_back": o["side"] == "sell",
                   "reply": f"Tu orden {'venció' if o['status'] == 'expired' else 'se canceló'}: te devolvemos lo reservado."}
            if o["side"] == "buy":  # give the daily-cap reservation back
                async with _CAP_LOCK:
                    _daily_add(player, -o["total_ars"])
                    _daily_add("*", -o["total_ars"])
        else:
            _orders_save(d)
            return {"ok": False, "reply": "La orden sigue pendiente.", "emeralds_delta": 0, "certificate": None}
        _orders_save(d)
        out["order_id"] = o["id"]
        return out


# ---- Portfolio view (Bóveda) ----------------------------------------------------------------------
async def portfolio_view(player: str) -> dict:
    pending = [o for o in await list_orders(player) if o["status"] == "pending"]
    recorded = price_source() == "mock" or orders_mode() != "simulator"
    positions: list[dict] = []
    cash = None
    if recorded:
        # DEMO/MOCK: nothing reached IOL, so the portfolio is what this player bought here
        async with _ORDERS_LOCK:
            mine = [o for o in _orders_load()["orders"] if o["player"] == player and o["status"] == "executed"
                    and o["kind"] not in ("stop_loss", "take_profit")]
        qty: dict[str, int] = {}
        spent = 0.0
        for o in mine:
            sign = 1 if o["side"] == "buy" else -1
            qty[o["symbol"]] = qty.get(o["symbol"], 0) + sign * int(o["quantity"])
            spent += sign * float(o["total_ars"])
        for sym, n in qty.items():
            if n <= 0 or sym not in BY_SYMBOL:
                continue
            try:
                px = (await quote(sym)).get("price_ars") or 0
            except Exception:  # noqa: BLE001
                px = 0
            inst = BY_SYMBOL[sym]
            positions.append({"symbol": sym, "name": inst["name"], "instrument_type": inst["instrument_type"],
                              "quantity": n, "value_ars": round(px * n, 2), "value_emeralds": emeralds(px * n) if px else 0})
        cash = round(float(iol._env("MOCK_CASH_ARS") or 10_000_000) - spent, 2)
    else:
        port = await iol.call("get_portfolio", {})
        rows = (port or {}).get("positions", []) if isinstance(port, dict) else []
        for p in rows:
            if not isinstance(p, dict):
                continue
            title = p.get("title") if isinstance(p.get("title"), dict) else {}
            sym = str(p.get("symbol") or p.get("asset") or title.get("symbol") or "").upper()
            inst = BY_SYMBOL.get(sym, {"name": sym, "instrument_type": str(p.get("type") or title.get("type") or "")})
            val = _num(p.get("valuation") or p.get("value") or p.get("valorizado")) or 0.0
            positions.append({"symbol": sym, "name": inst["name"], "instrument_type": inst["instrument_type"],
                              "quantity": _num(p.get("quantity") or p.get("cantidad")) or 0,
                              "value_ars": round(val, 2), "value_emeralds": emeralds(val) if val else 0})
        try:
            bal = await iol.call("get_balance", {})
            cash = _num(bal["arg_ars"]["totals"]["t0"])
        except Exception:  # noqa: BLE001
            cash = None
    return {"cash_ars": cash, "positions": positions, "pending": pending}


# ---- Stop loss / take profit (Terminal) ----------------------------------------------------------
async def protect(player: str, symbol: str, kind: str, trigger_price_ars: float, lots: int) -> dict:
    fail = lambda r: {"ok": False, "reply": r, "order_id": None}  # noqa: E731
    if symbol not in BY_SYMBOL or BY_SYMBOL[symbol]["instrument_type"] == "fci" or kind not in ("stop_loss", "take_profit") \
            or not 1 <= lots <= 50:
        return fail("Operación inválida.")
    q = await quote(symbol)
    mkt = q.get("price_ars")
    if not mkt:
        return fail("No hay precio para ese activo ahora.")
    t = float(trigger_price_ars)
    if kind == "stop_loss" and not (mkt * 0.7 <= t < mkt):
        return fail(f"El stop loss tiene que estar debajo del mercado ({mkt:,.0f}) y no más de 30% abajo.")
    if kind == "take_profit" and not (mkt < t <= mkt * 1.3):
        return fail(f"El take profit tiene que estar arriba del mercado ({mkt:,.0f}) y no más de 30% arriba.")
    total = t * lots
    if total > float(iol._env("MAX_ORDER_ARS") or 100000):
        return fail(f"Supera el tope por operación ({float(iol._env('MAX_ORDER_ARS') or 100000):,.0f} pesos).")
    label = "Stop loss" if kind == "stop_loss" else "Take profit"
    number, simulated = None, True
    if price_source() != "mock" and orders_mode() == "simulator":
        trip = await real_account_tripwire()
        if trip:
            return fail(f"Bloqueado por seguridad: {trip}")
        res = await iol.call("create_stop_loss_or_take_profit", {
            "asset": symbol, "market": q["market"], "type": kind, "trigger_price": round(t, 2),
            "quantity": lots * int(q.get("units_per_lot") or 1), "rationale": "Protección desde la Terminal IOL"})
        r = res.get("result", res) if isinstance(res, dict) else {}
        if not isinstance(r, dict) or res.get("is_error") or res.get("error"):
            return fail(f"IOL no aceptó el {label.lower()}: {str(res)[:160]}")
        number = str(r.get("alert_id") or r.get("id") or "?")
        simulated = False
    async with _ORDERS_LOCK:
        d = _orders_load()
        d["seq"] += 1
        oid = number if number and number != "?" else f"{'SL' if kind == 'stop_loss' else 'TP'}-{d['seq']}"
        d["orders"].append({"id": oid, "player": player, "symbol": symbol, "name": q["name"],
                            "instrument_type": q["instrument_type"], "side": "sell", "quantity": lots,
                            "price_ars": round(t, 2), "total_ars": round(total, 2), "kind": kind,
                            "villager_id": None, "status": "pending", "delivered": True, "created_at": time.time(),
                            "expires_at": None, "_iol_id": None if simulated else number, "_simulated": simulated,
                            "_emeralds": emeralds(total), "_certificate": None})
        _orders_save(d)
    demo = " (DEMO: no enviado a IOL)" if simulated else ""
    return {"ok": True, "reply": f"{label} activo: si {q['name']} llega a {t:,.0f} pesos se venden {lots}{demo}.",
            "order_id": oid}
