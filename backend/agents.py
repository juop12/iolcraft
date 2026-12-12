"""Villager agents that publish OFFERS (no chat).

Each trading villager picks an instrument from its specialty and a side. The backend sets the
price from the server-side quote (clamped to ±OFFER_MAX_PCT of market), so the model never
controls money. Gemini only writes the one-line reason (and may pick side/asset); if Gemini
is unavailable a rule-based offer is used so the demo never breaks.
"""
import json
import random
import time

from google import genai
from google.genai import types

import iol
import market

OFFER_TTL_S = 600
SPECIALTY = {
    "armorer": ["GGAL", "YPFD"], "weaponsmith": ["GGAL", "YPFD"], "toolsmith": ["GGAL", "YPFD"],
    "cartographer": ["AAPL", "MSFT", "TSLA"],
    "librarian": ["AL30"],
    "farmer": ["PRCPPEB"],
}
PERSONALITY = {  # how far from market the villager prices its offers (patient = further)
    "armorer": 0.03, "weaponsmith": 0.03, "toolsmith": 0.03, "cartographer": 0.02, "librarian": 0.015,
    "farmer": 0.0,
}
TITLES = {"armorer": "Herrero", "weaponsmith": "Herrero", "toolsmith": "Herrero", "cartographer": "Cartógrafo",
          "librarian": "Bibliotecario", "farmer": "Granjero", "cleric": "Clérigo", "nitwit": "Aldeano tonto"}

_offers: dict[str, dict] = {}   # villager_id -> offer (with absolute expiry)


def _gemini() -> genai.Client | None:
    key = iol._env("GEMINI_API_KEY")
    return genai.Client(api_key=key) if key else None


# ---- Gemini budget (free tier: gemini-3.5-flash-lite = 15 RPM / 500 RPD) ---------------
# We stay well below: at most GEMINI_MAX_PER_MIN per minute and GEMINI_MAX_PER_DAY per day.
# Over budget -> the rule-based offer is used, so the game never waits or fails.
_BUDGET_FILE = iol.ENV_FILE.with_name(".gemini_usage.json")
_minute: list[float] = []


def _take_budget() -> bool:
    now = time.time()
    _minute[:] = [t for t in _minute if now - t < 60]
    per_min = int(iol._env("GEMINI_MAX_PER_MIN") or 8)
    per_day = int(iol._env("GEMINI_MAX_PER_DAY") or 300)
    today = time.strftime("%Y-%m-%d")
    try:
        usage = json.loads(_BUDGET_FILE.read_text())
    except (OSError, ValueError):
        usage = {}
    if usage.get("date") != today:
        usage = {"date": today, "count": 0}
    if len(_minute) >= per_min or usage["count"] >= per_day:
        return False
    _minute.append(now)
    usage["count"] += 1
    _BUDGET_FILE.write_text(json.dumps(usage))
    return True


async def _ask_gemini(prompt: str, schema: dict) -> dict | None:
    client = _gemini()
    if not client or not _take_budget():
        return None
    try:
        resp = await client.aio.models.generate_content(
            model=iol._env("GEMINI_MODEL") or "gemini-3.5-flash-lite", contents=prompt,
            config=types.GenerateContentConfig(response_mime_type="application/json",
                                               response_json_schema=schema, temperature=0.7))
        return json.loads(resp.text)
    except Exception:  # noqa: BLE001 - fall back to rules
        return None


async def _fci_offer(villager_id: str) -> dict:
    """Farmer: an FCI subscription offer (the player BUYS cuotapartes for a fixed amount of pesos)."""
    fund = market.BY_SYMBOL[SPECIALTY["farmer"][0]]
    amount = float(iol._env("FCI_OFFER_ARS") or 10000)
    ai = await _ask_gemini(
        f"Sos el granjero del Edificio IOL en Minecraft. Ofrecés suscribir {amount:,.0f} pesos al fondo "
        f"{fund['name']} ({fund['symbol']}), un fondo de plazo fijo/money market en pesos de IOL. Escribí el motivo "
        "en UNA frase en español rioplatense (máx 110 caracteres), en primera persona, comparando con sembrar y "
        "cosechar de a poco. No prometas ganancias.",
        {"type": "object", "properties": {"reason": {"type": "string"}}, "required": ["reason"]})
    reason = str((ai or {}).get("reason") or "")[:140] or \
        "Como sembrar trigo: ponés de a poco en un fondo de corto plazo y la plata trabaja todos los días."
    em = market.emeralds(amount)
    # side is the VILLAGER's side, like every offer: "sell" = the villager sells, the player buys
    return {"villager_id": villager_id, "kind": "offer", "side": "sell", "symbol": fund["symbol"],
            "name": fund["name"], "instrument_type": "fci", "quantity": 1, "fci": True, "amount_ars": amount,
            "offer_price_ars": amount, "market_price_ars": amount, "offer_emeralds": em, "market_emeralds": em,
            "reason": reason, "sign": f"Fondo {fund['name'][:16]}: {em} esmeraldas",
            "_expires_at": time.time() + OFFER_TTL_S}


async def _trade_offer(villager_id: str, profession: str) -> dict:
    if profession == "farmer":
        return await _fci_offer(villager_id)
    symbols = SPECIALTY[profession]
    quotes = [await market.quote(s) for s in symbols]
    quotes = [q for q in quotes if q.get("price_ars")]
    if not quotes:
        raise RuntimeError("no prices")
    pick = random.choice(quotes)
    # 'buy' offers (villager buys from the player) only for assets the account already holds:
    # IOL rejects selling what isn't in the portfolio.
    try:
        port = await market.portfolio()
        held = {str(p.get("symbol") or p.get("asset") or "").upper() for p in (port or {}).get("positions", [])
                if isinstance(p, dict)}
    except Exception:  # noqa: BLE001
        held = set()
    side = random.choice(["sell", "buy"]) if pick["symbol"] in held else "sell"
    reason = None
    mkt = pick["price_ars"]
    pct = min(PERSONALITY.get(profession, 0.02), float(iol._env("OFFER_MAX_PCT") or 0.05))
    # villager sells below market (player buys cheaper, limit buy); buys above market (player sells higher)
    price = round(mkt * (1 - pct) if side == "sell" else mkt * (1 + pct), 2)
    # Gemini only EXPLAINS the offer the backend already decided (asset, side, price).
    verb_es = "VENDE" if side == "sell" else "COMPRA"
    ai = await _ask_gemini(
        f"Sos el {TITLES.get(profession, 'aldeano')} del Edificio IOL en Minecraft. Publicaste esta oferta: "
        f"tu {verb_es} 1 {pick['name']} ({pick['symbol']}) a {price:,.0f} pesos; el mercado está a {mkt:,.0f}. "
        f"Datos reales de IOL: variación de hoy {pick.get('day_change_pct')}%, máximo 52 semanas {pick.get('high_52w')}, "
        f"mínimo 52 semanas {pick.get('low_52w')}. Escribí el motivo de TU oferta en UNA frase en español rioplatense "
        "(máx 110 caracteres), en primera persona, coherente con que vos "
        f"{'vendés' if side == 'sell' else 'comprás'}, usando un dato real. No prometas ganancias.",
        {"type": "object", "properties": {"reason": {"type": "string"}}, "required": ["reason"]})
    if ai:
        reason = str(ai.get("reason") or "")[:140] or None
    if not reason:
        chg = pick.get("day_change_pct")
        reason = (f"{pick['name']} {'viene subiendo' if (chg or 0) > 0 else 'viene flojo'} hoy; "
                  f"{'vendo' if side == 'sell' else 'compro'} {int(pct * 100)}% "
                  f"{'abajo' if side == 'sell' else 'arriba'} del mercado si el precio llega.")
    verb = "Vendo" if side == "sell" else "Compro"
    return {"villager_id": villager_id, "kind": "offer", "side": side, "symbol": pick["symbol"],
            "name": pick["name"], "instrument_type": pick["instrument_type"], "quantity": 1,
            "offer_price_ars": price, "market_price_ars": mkt,
            "offer_emeralds": market.emeralds(price), "market_emeralds": market.emeralds(mkt),
            "reason": reason, "sign": f"{verb} {pick['name']} a {market.emeralds(price)} esmeraldas",
            "_expires_at": time.time() + OFFER_TTL_S}


async def _advice(villager_id: str, profession: str) -> dict:
    if profession == "nitwit":
        q = await market.quote(random.choice(["TSLA", "YPFD", "GGAL"]))
        chg = q.get("day_change_pct") or 0
        ai = await _ask_gemini(
            f"Sos el aldeano tonto de Minecraft. {q['name']} varió {chg:.1f}% hoy. Gritá una frase impulsiva y exagerada "
            "sobre comprar porque 'subió' (máx 38 caracteres) y aparte una frase corta que aclare que eso NO es invertir.",
            {"type": "object", "properties": {"sign": {"type": "string"}, "reason": {"type": "string"}},
             "required": ["sign", "reason"]})
        sign = (ai or {}).get("sign") or f"¡{q['name']} a la luna! ¡Comprá todo!"
        reason = (ai or {}).get("reason") or "Comprar por lo que subió ayer no es invertir: es apostar."
        return {"villager_id": villager_id, "kind": "advice", "sign": sign[:40], "reason": reason[:160],
                "_expires_at": time.time() + OFFER_TTL_S}
    # cleric: portfolio advice
    port = await market.portfolio()
    positions = port.get("positions", []) if isinstance(port, dict) else []
    total = (port or {}).get("total_valuation") or 0
    ai = await _ask_gemini(
        "Sos el clérigo asesor de cartera del Edificio IOL en Minecraft. Cartera real del jugador (simulador): "
        f"{json.dumps({'positions': positions[:15], 'total_valuation': total}, ensure_ascii=False)[:3000]}. "
        "Dá UN consejo de diversificación: 'sign' (máx 38 caracteres) y 'reason' (una frase, máx 150 caracteres). "
        "Si no hay posiciones, aconsejá arrancar de a poco y diversificar.",
        {"type": "object", "properties": {"sign": {"type": "string"}, "reason": {"type": "string"}},
         "required": ["sign", "reason"]})
    if ai:
        sign, reason = ai.get("sign", ""), ai.get("reason", "")
    elif not positions:
        sign, reason = "Cartera vacía: arrancá de a poco", "Empezá con poco y repartí entre tipos de instrumento."
    else:
        sign, reason = f"Tenés {len(positions)} activos", "Revisá que ningún activo pese más del 30% de tu cartera."
    return {"villager_id": villager_id, "kind": "advice", "sign": sign[:40], "reason": reason[:160],
            "_expires_at": time.time() + OFFER_TTL_S}


def _public(o: dict) -> dict:
    out = {k: v for k, v in o.items() if not k.startswith("_")}
    out["expires_in_s"] = max(0, int(o["_expires_at"] - time.time()))
    return out


async def get_offer(villager_id: str, profession: str) -> dict:
    o = _offers.get(villager_id)
    if not o or o["_expires_at"] <= time.time():
        if profession in SPECIALTY:
            o = await _trade_offer(villager_id, profession)
        elif profession in ("cleric", "nitwit"):
            o = await _advice(villager_id, profession)
        else:
            o = {"villager_id": villager_id, "kind": "advice", "sign": "Hmm...", "reason": "No tengo ofertas.",
                 "_expires_at": time.time() + OFFER_TTL_S}
        _offers[villager_id] = o
    return _public(o)


async def accept_offer(player: str, villager_id: str, expected_symbol: str = "", expected_side: str = "",
                       expected_quantity: int = 0) -> dict:
    o = _offers.get(villager_id)
    if not o or o.get("kind") != "offer" or o["_expires_at"] <= time.time():
        return {"ok": False, "reply": "Esa oferta ya venció.", "emeralds_delta": 0, "certificate": None}
    # Refuse if the offer changed since the player saw it (stale menu / trade screen).
    if (expected_symbol and expected_symbol != o["symbol"]) or (expected_side and expected_side != o["side"]) \
            or (expected_quantity and expected_quantity != int(o["quantity"])):
        return {"ok": False, "reply": "La oferta cambió. Mirá la nueva y probá otra vez.", "emeralds_delta": 0,
                "certificate": None}
    # the villager SELLS -> the player BUYS with a limit order (and vice versa)
    player_side = "buy" if o["side"] == "sell" else "sell"
    order_type = "subscription" if o.get("fci") else "limit"
    res = await market.place(player, o["symbol"], player_side, int(o["quantity"]), order_type,
                             float(o["offer_price_ars"]), f"Oferta del aldeano: {o['reason']}"[:140],
                             villager_id=villager_id)
    if res["ok"]:
        _offers.pop(villager_id, None)  # the villager will publish a new one
    return res
