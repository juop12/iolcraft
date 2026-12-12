"""IOL Craft backend: HTTP API for the Minecraft mod (contract: docs/api-contract.md).

Run:  .venv/bin/uvicorn app:app --port 8000
"""
import hmac
import logging
import time
from collections import defaultdict, deque

from fastapi import Depends, FastAPI, HTTPException, Request
from pydantic import BaseModel, Field

import agents
import iol

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
log = logging.getLogger("iolcraft")
app = FastAPI(title="IOL Craft backend", docs_url=None, redoc_url=None, openapi_url=None)

# ---- Abuse protection -------------------------------------------------------------------
# 1) Access key: IOLCRAFT_ACCESS_KEY must be set (else 503); every request needs the header
#    X-IOLCraft-Key with that value (the mod reads it from config/iolcraft.properties).
#    It MUST be set before deploying publicly; the key is given to judges privately.
# 2) Rate limits per IP and per player, plus a global daily cap (protects the Gemini quota
#    and the IOL account from bots).
PER_IP_PER_MIN = 20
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


async def guard(request: Request):
    key = iol._env("IOLCRAFT_ACCESS_KEY")
    if not key:  # fail closed: never serve without an access key configured
        raise HTTPException(status_code=503, detail="access key not configured on the server")
    if not hmac.compare_digest(request.headers.get("X-IOLCraft-Key", ""), key):
        raise HTTPException(status_code=401, detail="missing or wrong access key")
    ip = request.client.host if request.client else "?"
    if not _rate_ok(f"ip:{ip}", PER_IP_PER_MIN):
        raise HTTPException(status_code=429, detail="too many requests, slow down")
    today = time.strftime("%Y-%m-%d")
    if _day["date"] != today:
        _day.update(date=today, count=0)
    _day["count"] += 1
    if _day["count"] > int(iol._env("DAILY_REQUEST_LIMIT") or 1000):
        raise HTTPException(status_code=429, detail="daily limit reached")


class ChatIn(BaseModel):
    player: str = Field(max_length=32)
    villager_id: str = Field(max_length=64)
    profession: str = Field(default="none", max_length=32)
    message: str = Field(max_length=300)
    emeralds_in_inventory: int = Field(default=0, ge=0, le=100000)


class OrderIn(BaseModel):
    player: str = Field(max_length=32)
    order_id: str = Field(max_length=32)


@app.get("/health", dependencies=[Depends(guard)])
async def health():
    try:
        bal = await iol.call("get_balance")
        usd = bal["arg_usd"]["totals"]["t0"] if isinstance(bal, dict) else None
        return {"ok": True, "iol_connected": True,
                "orders_mode": iol._env("ORDERS_MODE").lower() or "off", "arg_usd_t0": usd}
    except Exception as e:  # noqa: BLE001
        return {"ok": False, "iol_connected": False, "error": str(e)[:300]}


@app.post("/chat", dependencies=[Depends(guard)])
async def chat(body: ChatIn):
    if not _rate_ok(f"player:{body.player}", PER_PLAYER_PER_MIN):
        raise HTTPException(status_code=429, detail="too many messages from this player")
    log.info("chat %s -> %s: %s", body.player, body.profession, body.message)
    try:
        out = await agents.chat(body.player, body.villager_id, body.profession, body.message,
                                body.emeralds_in_inventory)
    except Exception as e:  # noqa: BLE001 - the game should always get a readable reply
        log.exception("chat failed")
        out = {"reply": f"Hmm... no puedo pensar ahora ({type(e).__name__}: {str(e)[:150]})", "pending_order": None}
    log.info("reply: %s | pending=%s", out["reply"][:200], out["pending_order"])
    return out


@app.post("/confirm", dependencies=[Depends(guard)])
async def confirm(body: OrderIn):
    log.info("confirm %s %s", body.player, body.order_id)
    try:
        out = await agents.confirm(body.player, body.order_id)
    except Exception as e:  # noqa: BLE001
        log.exception("confirm failed")
        out = {"ok": False, "reply": f"Error al enviar la orden: {str(e)[:150]}", "certificate": None,
               "emeralds_charged": 0}
    log.info("confirm result: %s", out)
    return out


@app.post("/cancel", dependencies=[Depends(guard)])
async def cancel(body: OrderIn):
    return agents.cancel(body.player, body.order_id)
