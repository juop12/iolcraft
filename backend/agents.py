"""Villager agents: Gemini + IOL MCP tools, one specialist per Minecraft profession.

The agent can only READ and VALIDATE. It never places orders: when it has a valid order it
calls the local tool `propose_order`, the player confirms in the game, and app.py places it.
"""
import json
import math
import os
import uuid
from dataclasses import dataclass, field

from google import genai
from google.genai import types

import iol

ARS_PER_EMERALD = 1000
MAX_TOOL_ROUNDS = 8

READ_TOOLS = ["get_asset_quote", "get_asset_info", "get_price_history", "get_intraday_prices",
              "get_next_corporate_events", "get_balance", "get_portfolio"]

COMMON_RULES = f"""
Sos un aldeano de Minecraft dentro del "Edificio IOL", y sos un agente de IA que usa el MCP de IOL
sobre la cuenta del jugador (cuenta del SIMULADOR de la hackathon).
Reglas:
- Respondé SIEMPRE en español rioplatense, corto (máximo 4 frases, es un chat de Minecraft), con onda
  de aldeano ("Hmm!"), pero claro. Sin markdown, sin tablas, sin emojis.
- 1 esmeralda = {ARS_PER_EMERALD} pesos. Si el jugador habla en esmeraldas, convertí a pesos.
- Usá las herramientas de IOL para datos reales (precios, info, cartera). No inventes precios.
- Si es fin de semana o el mercado está cerrado, avisá que el precio es del último cierre y que la orden
  quedaría pendiente.
- No prometas ganancias. Explicá el riesgo en una frase. La decisión es del jugador.
- Nunca operes por tu cuenta. Para comprar o vender: primero validate_order; si es válida, llamá a
  propose_order con los MISMOS datos y el validation_id, y pedile al jugador que escriba CONFIRMAR.
  Tipo de orden: SIEMPRE "limit" con limit_price = último precio de get_asset_quote, settlement_term "t1",
  usá quantity (cantidad entera de unidades), y en rationale poné las palabras del jugador o "unspecified".
- Los CEDEARs y acciones argentinas operan en market "BCBA" (en pesos).
"""

PROFESSIONS = {
    "cartographer": ("Cartógrafo", "Especialista en CEDEARs (empresas de afuera, ej. AAPL, MSFT, KO, TSLA) y dólar MEP. "
                     "Explicás qué es un CEDEAR y el tipo de cambio implícito.", True, []),
    "blacksmith": ("Herrero", "Especialista en acciones argentinas (GGAL, YPFD, PAMP, BMA...). Explicás cada empresa local.",
                   True, []),
    "librarian": ("Bibliotecario", "Especialista en renta fija: bonos y letras (AL30, GD30, letras). Explicás TIR, cupones y plazos.",
                  True, ["get_yield_curves", "get_yield_curve", "get_fixed_income_analytics", "simulate_fixed_income_by_amount"]),
    "farmer": ("Granjero", "Especialista en FCI (fondos comunes de inversión) para arrancar. Explicás los fondos y su riesgo. "
               "Por ahora no suscribís fondos: explicá y recomendá hablar con el cartógrafo o el herrero para comprar.",
               False, ["get_fci_funds"]),
    "cleric": ("Clérigo", "Asesor de cartera: revisás la cartera del jugador, medís diversificación y frenás ventas por pánico. "
               "No operás: aconsejás.", False, []),
    "nitwit": ("Aldeano tonto", "No tenés acceso a la cuenta. Hablás de lo que 'subió ayer' y de corazonadas, y así enseñás "
               "lo que NO hay que hacer. Al final siempre aclarás, medio en broma, que eso no es invertir.", False, None),
}
ALIASES = {"armorer": "blacksmith", "weaponsmith": "blacksmith", "toolsmith": "blacksmith"}
DEFAULT = ("Corredor", "Corredor general del Edificio IOL: explicás instrumentos y operás acciones y CEDEARs.", True, [])

PROPOSE_ORDER = types.FunctionDeclaration(
    name="propose_order",
    description="Show a VALIDATED limit order to the player for confirmation. Use exactly the same asset, market, side, type, settlement_term, quantity and limit_price you passed to validate_order, plus its validation_id.",
    parameters_json_schema={
        "type": "object",
        "properties": {
            "validation_id": {"type": "string"},
            "asset": {"type": "string"}, "market": {"type": "string"},
            "side": {"type": "string", "enum": ["buy", "sell"]},
            "type": {"type": "string"}, "settlement_term": {"type": "string"},
            "quantity": {"type": "number"}, "limit_price": {"type": "number"},
            "instrument_type": {"type": "string", "enum": ["accion", "cedear", "bono", "fci"]},
            "rationale": {"type": "string"},
        },
        "required": ["validation_id", "asset", "market", "side", "type", "settlement_term",
                     "quantity", "limit_price", "instrument_type"],
    },
)


@dataclass
class PendingOrder:
    order_id: str
    player: str
    args: dict            # exact arguments for place_order
    instrument_type: str
    price_ars: float

    @property
    def total_ars(self) -> float:
        return round(self.price_ars * float(self.args.get("quantity") or 0), 2)

    @property
    def emeralds(self) -> int:
        return max(1, math.ceil(self.total_ars / ARS_PER_EMERALD))

    def to_json(self) -> dict:
        return {"order_id": self.order_id, "side": self.args["side"], "symbol": self.args["asset"],
                "market": self.args["market"], "instrument_type": self.instrument_type,
                "quantity": self.args.get("quantity"), "price_ars": self.price_ars,
                "total_ars": self.total_ars, "emeralds": self.emeralds}


@dataclass
class Memory:
    history: dict = field(default_factory=dict)        # (player, villager_id) -> list[Content]
    pending: dict = field(default_factory=dict)        # order_id -> PendingOrder


MEMORY = Memory()


def _client() -> genai.Client:
    key = iol._env("GEMINI_API_KEY")
    if not key:
        raise RuntimeError("GEMINI_API_KEY is empty in backend/.env")
    return genai.Client(api_key=key)


def _model() -> str:
    return iol._env("GEMINI_MODEL") or "gemini-flash-latest"


def _clean_schema(schema: dict) -> dict:
    """Drop JSON-schema keys Gemini rejects."""
    drop = {"$schema", "additionalProperties", "title", "$defs", "definitions"}
    if isinstance(schema, dict):
        return {k: _clean_schema(v) for k, v in schema.items() if k not in drop}
    if isinstance(schema, list):
        return [_clean_schema(x) for x in schema]
    return schema


async def chat(player: str, villager_id: str, profession: str, message: str, emeralds: int) -> dict:
    prof = ALIASES.get(profession, profession)
    title, role, can_trade, extra = PROFESSIONS.get(prof, DEFAULT)
    allowed = [] if extra is None else READ_TOOLS + extra + (["validate_order"] if can_trade else [])

    system = (f"Sos el aldeano {title} del Edificio IOL. {role}\n{COMMON_RULES}\n"
              f"El jugador se llama {player} y tiene {emeralds} esmeraldas en el inventario "
              f"(= {emeralds * ARS_PER_EMERALD} pesos)."
              + ("" if can_trade else "\nVos NO podés operar: si te piden comprar o vender, derivá al especialista."))

    key = (player, villager_id)
    history = MEMORY.history.setdefault(key, [])
    history.append(types.Content(role="user", parts=[types.Part(text=message)]))

    client = _client()
    proposed: PendingOrder | None = None
    validated: dict[str, dict] = {}   # validation_id -> exact args IOL validated (trusted)

    async with iol.session() as s:
        decls = []
        if allowed:
            for t in (await s.list_tools()).tools:
                if t.name in allowed:
                    decls.append(types.FunctionDeclaration(
                        name=t.name, description=(t.description or "")[:1500],
                        parameters_json_schema=_clean_schema(t.input_schema)))
            if can_trade:
                decls.append(PROPOSE_ORDER)
        config = types.GenerateContentConfig(
            system_instruction=system,
            tools=[types.Tool(function_declarations=decls)] if decls else None,
            automatic_function_calling=types.AutomaticFunctionCallingConfig(disable=True),
            temperature=0.4,
        )

        for _ in range(MAX_TOOL_ROUNDS):
            resp = await client.aio.models.generate_content(model=_model(), contents=history, config=config)
            cand = resp.candidates[0].content if resp.candidates else None
            if cand is None:
                break
            history.append(cand)
            calls = [p.function_call for p in (cand.parts or []) if p.function_call]
            if not calls:
                break
            responses = []
            for fc in calls:
                args = dict(fc.args or {})
                if fc.name == "propose_order":
                    # Trust only what IOL validated: the order shown, capped and charged is built from the
                    # validate_order arguments, never from numbers the model makes up here.
                    v = validated.get(str(args.get("validation_id")))
                    keys = ("asset", "market", "side", "type", "settlement_term", "quantity", "limit_price")
                    if v is None:
                        out = {"error": "validation_id unknown: call validate_order first and use its validation_id"}
                    elif any(str(v.get(k)) != str(args.get(k)) for k in keys):
                        out = {"error": "propose_order must use exactly the arguments passed to validate_order"}
                    elif v.get("type") != "limit" or not v.get("limit_price") or not v.get("quantity") \
                            or float(v["quantity"]) <= 0 or float(v["limit_price"]) <= 0:
                        out = {"error": "only limit orders with positive quantity and limit_price are allowed"}
                    else:
                        place_args = {k: v[k] for k in keys}
                        place_args["validation_id"] = args["validation_id"]
                        place_args["rationale"] = str(v.get("rationale") or "unspecified")[:200]
                        proposed = PendingOrder(uuid.uuid4().hex[:8], player, place_args,
                                                str(args.get("instrument_type") or "accion"),
                                                float(v["limit_price"]))
                        MEMORY.pending[proposed.order_id] = proposed
                        out = {"ok": True, "shown_to_player": proposed.to_json()}
                elif fc.name in allowed:
                    try:
                        out = iol.result_to_python(await s.call_tool(fc.name, args))
                    except Exception as e:  # noqa: BLE001 - give the model the error
                        out = {"error": str(e)[:500]}
                    if fc.name == "validate_order" and isinstance(out, dict) and out.get("validation_id"):
                        validated[str(out["validation_id"])] = args
                else:
                    out = {"error": f"tool {fc.name} not allowed for this villager"}
                if not isinstance(out, dict):
                    out = {"result": out}
                responses.append(types.Part.from_function_response(name=fc.name, response=out))
            history.append(types.Content(role="user", parts=responses))

    reply = "".join(p.text for p in (history[-1].parts or []) if getattr(p, "text", None)) if history else ""
    if not reply:
        reply = "Hmm... dame un segundo, se me trabó el libro de cuentas. ¿Me lo repetís?"
    del history[:-30]  # keep memory bounded
    return {"reply": reply.strip(), "pending_order": proposed.to_json() if proposed else None}


async def confirm(player: str, order_id: str) -> dict:
    order = MEMORY.pending.get(order_id)
    if not order or order.player != player:
        return {"ok": False, "reply": "No tengo ninguna operación pendiente con ese número.", "certificate": None,
                "emeralds_charged": 0}
    del MEMORY.pending[order_id]
    certificate = {"symbol": order.args["asset"], "instrument_type": order.instrument_type,
                   "quantity": order.args.get("quantity"), "price_ars": order.price_ars}

    # SAFETY: the IOL login can see both the simulator and the REAL account, and nothing in the
    # MCP proves which one place_order hits. So by default NO order is ever sent (ORDERS_MODE=off):
    # the player gets a demo certificate marked "no enviada". Only after the organizers confirm
    # that orders from this connection go to the simulator, set ORDERS_MODE=simulator in .env.
    mode = iol._env("ORDERS_MODE").lower() or "off"
    if mode != "simulator":
        return {"ok": True, "emeralds_charged": order.emeralds,
                "reply": "Modo demo: la orden fue validada por IOL pero NO se envió (ORDERS_MODE=off). "
                         "Te doy un certificado de demostración.",
                "certificate": {**certificate, "order_number": "DEMO", "status": "demo (no enviada)"}}
    max_ars = float(iol._env("MAX_ORDER_ARS") or 100000)
    if order.total_ars > max_ars:
        return {"ok": False, "certificate": None, "emeralds_charged": 0,
                "reply": f"Bloqueado: la orden supera el máximo por operación ({max_ars:.0f} pesos)."}

    result = await iol.call("place_order", order.args)
    text = json.dumps(result, ensure_ascii=False)
    ok = isinstance(result, dict) and not result.get("is_error") and not result.get("error")
    if not ok:
        return {"ok": False, "reply": f"IOL rechazó la orden: {text[:200]}", "certificate": None,
                "emeralds_charged": 0}
    number = str(result.get("order_id") or result.get("order_number") or result.get("id") or "?")
    status = str(result.get("status") or result.get("state") or "enviada")
    return {"ok": True,
            "reply": f"¡Listo! Orden enviada al simulador de IOL (n° {number}, estado: {status}). Acá tenés tu certificado.",
            "certificate": {**certificate, "order_number": number, "status": status},
            "emeralds_charged": order.emeralds}


def cancel(player: str, order_id: str) -> dict:
    order = MEMORY.pending.get(order_id)
    if order and order.player == player:
        del MEMORY.pending[order_id]
    return {"ok": True, "reply": "Operación cancelada. Cuando quieras, volvemos a hablar."}
