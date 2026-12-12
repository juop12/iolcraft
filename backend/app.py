"""IOL Craft backend: HTTP API for the Minecraft mod (contract: docs/api-contract.md).

Run:  .venv/bin/uvicorn app:app --port 8000
"""
import hmac
import os
import logging
import time
from collections import defaultdict, deque

from fastapi import Depends, FastAPI, HTTPException, Request
from pydantic import BaseModel, Field

import agents
import iol
import market

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
log = logging.getLogger("iolcraft")
app = FastAPI(title="IOL Craft backend", docs_url=None, redoc_url=None, openapi_url=None)

# ---- Abuse protection -------------------------------------------------------------------
# 1) Access key: IOLCRAFT_ACCESS_KEY must be set (else 503); every request needs the header
#    X-IOLCraft-Key with that value (the mod reads it from config/iolcraft.properties).
#    It MUST be set before deploying publicly; the key is given to judges privately.
# 2) Rate limits per IP and per player, plus a global daily cap (protects the Gemini quota
#    and the IOL account from bots).
PER_IP_PER_MIN = int(os.environ.get("PER_IP_PER_MIN") or 120)  # offer signs alone poll ~12/min per village
PER_PLAYER_PER_MIN = 8
_hits: dict[str, deque] = defaultdict(deque)
_day = {"date": "", "count": 0}


def _rate_ok(bucket: str, limit: int, window: float = 60.0) -> bool:
    now = time.monotonic()
    q = _hits[bucket]
    while q and now - q[0] > window:
        q.popleft()
    if len(q) >= limit:
        return False
    q.append(now)
    return True


ON_RENDER = bool(os.environ.get("RENDER"))  # Render sets RENDER=true in every service


def client_ip(request: Request) -> str:
    """Caller IP for rate limiting. Behind Render's proxy (Cloudflare in front) the socket peer is the
    proxy, so use CF-Connecting-IP (set by Cloudflare, overwritten on every request) or the LAST
    X-Forwarded-For hop (the one Render's proxy appended; earlier hops are client-controlled)."""
    if ON_RENDER:
        cf = request.headers.get("cf-connecting-ip", "").strip()
        if cf:
            return cf
        xff = [h.strip() for h in request.headers.get("x-forwarded-for", "").split(",") if h.strip()]
        if xff:
            return xff[-1]
    return request.client.host if request.client else "?"


async def guard(request: Request):
    key = iol._env("IOLCRAFT_ACCESS_KEY")
    if not key:  # fail closed: never serve without an access key configured
        raise HTTPException(status_code=503, detail="access key not configured on the server")
    if not hmac.compare_digest(request.headers.get("X-IOLCraft-Key", ""), key):
        raise HTTPException(status_code=401, detail="missing or wrong access key")
    ip = client_ip(request)
    if not _rate_ok(f"ip:{ip}", PER_IP_PER_MIN):
        raise HTTPException(status_code=429, detail="too many requests, slow down")
    today = time.strftime("%Y-%m-%d")
    if _day["date"] != today:
        _day.update(date=today, count=0)
    _day["count"] += 1
    if _day["count"] > int(iol._env("DAILY_REQUEST_LIMIT") or 1000):
        raise HTTPException(status_code=429, detail="daily limit reached")


class OrderIn(BaseModel):
    player: str = Field(max_length=32)
    symbol: str = Field(max_length=12)
    side: str = Field(pattern="^(buy|sell)$")
    quantity: int = Field(ge=1, le=50)


class AcceptIn(BaseModel):
    player: str = Field(max_length=32)
    villager_id: str = Field(max_length=64)
    expected_symbol: str = Field(default="", max_length=12)
    expected_side: str = Field(default="", max_length=8)
    expected_quantity: int = Field(default=0, ge=0, le=50)


def _fail(e: Exception) -> dict:
    log.exception("request failed")
    return {"ok": False, "reply": f"Error con IOL: {type(e).__name__}", "emeralds_delta": 0, "certificate": None}


@app.get("/ping")
async def ping():
    """Public liveness check for Render (no key, no data)."""
    return {"ok": True}


@app.get("/health", dependencies=[Depends(guard)])
async def health():
    if market.price_source() == "mock":
        return {"ok": True, "iol_connected": False, "price_source": "mock",
                "orders_mode": market.orders_mode(), "arg_usd_t0": None}
    try:
        bal = await iol.call("get_balance")
        usd = bal["arg_usd"]["totals"]["t0"] if isinstance(bal, dict) else None
        return {"ok": True, "iol_connected": True, "price_source": "iol",
                "orders_mode": market.orders_mode(), "arg_usd_t0": usd}
    except Exception as e:  # noqa: BLE001
        return {"ok": False, "iol_connected": False, "price_source": "iol", "error": str(e)[:300]}


@app.get("/instruments", dependencies=[Depends(guard)])
async def instruments():
    out = []
    for inst in market.INSTRUMENTS + market.FCI_FUNDS:
        try:
            q = await market.quote(inst["symbol"])
            if inst["instrument_type"] == "fci" and not q.get("price_ars"):
                continue  # funds only when a quote is available
            out.append(q)
        except Exception:  # noqa: BLE001 - show the instrument without price
            log.exception("quote %s failed", inst["symbol"])
            out.append({**inst, "price_ars": None, "price_emeralds": None, "day_change_pct": None,
                        "high_52w": None, "low_52w": None})
    return {"instruments": [{k: v for k, v in i.items() if k != "units_per_lot"} for i in out]}


@app.post("/terminal/order", dependencies=[Depends(guard)])
async def terminal_order(body: OrderIn):
    log.info("terminal %s %s %s x%s", body.player, body.side, body.symbol, body.quantity)
    try:
        out = await market.place(body.player, body.symbol.upper(), body.side, body.quantity, "market", None,
                                 "Terminal IOL (Minecraft)")
    except Exception as e:  # noqa: BLE001
        out = _fail(e)
    log.info("terminal result: %s", out)
    return out


@app.get("/offer", dependencies=[Depends(guard)])
async def offer(villager_id: str, profession: str = "none"):
    if len(villager_id) > 64 or len(profession) > 32:
        raise HTTPException(status_code=400, detail="bad params")
    try:
        return await agents.get_offer(villager_id, profession)
    except Exception:  # noqa: BLE001
        log.exception("offer failed")
        return {"villager_id": villager_id, "kind": "advice", "sign": "Hmm... sin señal de IOL",
                "reason": "No pude consultar el mercado. Probá en un rato.", "expires_in_s": 30}


@app.post("/offer/accept", dependencies=[Depends(guard)])
async def offer_accept(body: AcceptIn):
    log.info("accept %s %s", body.player, body.villager_id)
    try:
        out = await agents.accept_offer(body.player, body.villager_id, body.expected_symbol,
                                        body.expected_side, body.expected_quantity)
    except Exception as e:  # noqa: BLE001
        out = _fail(e)
    log.info("accept result: %s", out)
    return out


class ModeIn(BaseModel):
    player: str = Field(max_length=32)
    mode: str = Field(pattern="^(off|simulator)$")


@app.get("/mode", dependencies=[Depends(guard)])
async def get_mode():
    return {"mode": market.orders_mode()}


@app.post("/mode", dependencies=[Depends(guard)])
async def set_mode(body: ModeIn, request: Request):
    # The shared access key is NOT enough to change the orders mode: only requests from this same
    # machine (the operator's own game + backend) may flip it. On a deployed backend the mode stays
    # whatever .env ORDERS_MODE says. The mod additionally limits the vault lever to world operators.
    # Deployed (Render): never changeable at runtime; behind a proxy "localhost" could be spoofed.
    if ON_RENDER or (request.client.host if request.client else "") not in ("127.0.0.1", "::1"):
        raise HTTPException(status_code=403, detail="the orders mode can only be changed on the backend's machine")
    mode = market.set_orders_mode(body.mode)
    log.warning("orders mode set to %s by %s (vault lever)", mode, body.player)
    return {"ok": True, "mode": mode}


class PlayerOrderIn(BaseModel):
    player: str = Field(max_length=32)
    order_id: str = Field(max_length=40)


class ProtectIn(BaseModel):
    player: str = Field(max_length=32)
    symbol: str = Field(max_length=12)
    kind: str = Field(pattern="^(stop_loss|take_profit)$")
    trigger_price_ars: float = Field(gt=0)
    quantity: int = Field(ge=1, le=50)


def _check_player(player: str) -> None:
    if not player or len(player) > 32:
        raise HTTPException(status_code=400, detail="bad player")


@app.get("/orders", dependencies=[Depends(guard)])
async def orders(player: str):
    _check_player(player)
    try:
        return {"orders": await market.list_orders(player)}
    except Exception:  # noqa: BLE001
        log.exception("orders failed")
        return {"orders": []}


@app.post("/orders/cancel", dependencies=[Depends(guard)])
async def orders_cancel(body: PlayerOrderIn):
    log.info("cancel %s %s", body.player, body.order_id)
    try:
        return await market.cancel(body.player, body.order_id)
    except Exception as e:  # noqa: BLE001
        log.exception("cancel failed")
        return {"ok": False, "reply": f"Error con IOL: {type(e).__name__}"}


@app.post("/orders/settle", dependencies=[Depends(guard)])
async def orders_settle(body: PlayerOrderIn):
    try:
        out = await market.settle(body.player, body.order_id)
    except Exception as e:  # noqa: BLE001
        out = _fail(e)
    log.info("settle %s %s -> %s", body.player, body.order_id, out.get("action"))
    return out


@app.get("/portfolio", dependencies=[Depends(guard)])
async def portfolio(player: str):
    _check_player(player)
    try:
        return await market.portfolio_view(player)
    except Exception:  # noqa: BLE001
        log.exception("portfolio failed")
        return {"cash_ars": None, "positions": [], "pending": [], "error": "No pude leer la cartera de IOL."}


@app.post("/terminal/protect", dependencies=[Depends(guard)])
async def terminal_protect(body: ProtectIn):
    log.info("protect %s %s %s %s x%s", body.player, body.kind, body.symbol, body.trigger_price_ars, body.quantity)
    try:
        return await market.protect(body.player, body.symbol.upper(), body.kind, body.trigger_price_ars, body.quantity)
    except Exception as e:  # noqa: BLE001
        log.exception("protect failed")
        return {"ok": False, "reply": f"Error con IOL: {type(e).__name__}", "order_id": None}
