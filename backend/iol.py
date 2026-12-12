"""Thin async client for the IOL MCP server (streamable HTTP + OAuth bearer token)."""
import asyncio
import base64
import json
import logging
import os
import threading
import time
from contextlib import asynccontextmanager
from pathlib import Path

import httpx2
from dotenv import load_dotenv
from mcp import ClientSession
from mcp.client.streamable_http import streamable_http_client

ENV_FILE = Path(__file__).with_name(".env")
MCP_URL = "https://mcp.invertironline.com"
UA = "IOLCraft/0.1 (HackaIOL hackathon)"
log = logging.getLogger("iolcraft.iol")


def _env(name: str) -> str:
    load_dotenv(ENV_FILE, override=True)
    return os.environ.get(name, "")


# ---- Token store ------------------------------------------------------------------------------
# IOL ROTATES the refresh token on every refresh, so the newest pair must never be lost or reused.
#  - Kept in memory (source of truth while the process lives), guarded by a lock.
#  - Local: also written to backend/.env (if it exists), as before.
#  - Render (RENDER_API_KEY + RENDER_SERVICE_ID set): also saved as the service's env vars through the
#    Render API, and read back from the API on boot, because Render only applies env var changes on
#    the next deploy and its disk is wiped when the free instance sleeps.
_tokens: dict[str, str] = {}
_lock = threading.Lock()
_last_refresh = 0.0
_refresh_blocked_until = 0.0  # after a failed refresh (e.g. 429), wait instead of hammering /token
_sem = None  # limits concurrent IOL sessions
_boot_loaded = False
RENDER_API = "https://api.render.com/v1"


def _render_creds() -> tuple[str, str] | None:
    key, sid = os.environ.get("RENDER_API_KEY", ""), os.environ.get("RENDER_SERVICE_ID", "")
    return (key, sid) if key and sid else None


def _load_from_render() -> None:
    """On first use, take the newest saved tokens from the Render API (if configured)."""
    global _boot_loaded
    if _boot_loaded:
        return
    _boot_loaded = True
    creds = _render_creds()
    if not creds:
        return
    try:
        r = httpx2.get(f"{RENDER_API}/services/{creds[1]}/env-vars", params={"limit": 100},
                       headers={"Authorization": f"Bearer {creds[0]}", "Accept": "application/json"}, timeout=20)
        r.raise_for_status()
        for item in r.json():
            ev = item.get("envVar", item) if isinstance(item, dict) else {}
            if ev.get("key") in ("IOL_MCP_ACCESS_TOKEN", "IOL_MCP_REFRESH_TOKEN") and ev.get("value"):
                _tokens[ev["key"]] = ev["value"]
        log.info("loaded IOL tokens from the Render API")
    except Exception as e:  # noqa: BLE001 - fall back to the deployed env vars
        log.warning("could not read tokens from the Render API (%s)", type(e).__name__)


def _save_to_render(pairs: dict[str, str]) -> None:
    creds = _render_creds()
    if not creds:
        return
    for k, v in pairs.items():
        try:
            r = httpx2.put(f"{RENDER_API}/services/{creds[1]}/env-vars/{k}", json={"value": v}, timeout=20,
                           headers={"Authorization": f"Bearer {creds[0]}", "Accept": "application/json"})
            r.raise_for_status()
        except Exception as e:  # noqa: BLE001 - never log the value
            log.warning("could not save %s to the Render API (%s)", k, type(e).__name__)


def token(name: str) -> str:
    """Current IOL token (memory first, then Render API on boot, then env/.env)."""
    if not _tokens:
        with _lock:
            _load_from_render()
    return _tokens.get(name) or _env(name)


def refresh_access_token() -> bool:
    """Use the refresh token to get a new access token; returns True on success. Thread-safe."""
    global _last_refresh, _refresh_blocked_until
    with _lock:
        if time.time() < _refresh_blocked_until:
            return False  # cooling down after a failed refresh
        _load_from_render()
        if time.time() - _last_refresh < 10:  # another request just refreshed: use its tokens
            return True
        refresh = _tokens.get("IOL_MCP_REFRESH_TOKEN") or _env("IOL_MCP_REFRESH_TOKEN")
        client_id = _env("IOL_MCP_CLIENT_ID")
        if not refresh or not client_id:
            return False
        r = httpx2.post(f"{MCP_URL}/token", headers={"User-Agent": UA, "Accept": "application/json"}, data={
            "grant_type": "refresh_token", "refresh_token": refresh, "client_id": client_id, "resource": MCP_URL})
        if r.status_code != 200:
            try:
                wait = float(r.headers.get("Retry-After") or 0)
            except ValueError:
                wait = 0
            wait = max(wait, 90 if r.status_code == 429 else 30)
            _refresh_blocked_until = time.time() + wait
            log.warning("IOL token refresh failed (HTTP %s); next try in %.0f s", r.status_code, wait)
            return False
        tok = r.json()
        new = {"IOL_MCP_ACCESS_TOKEN": tok["access_token"],
               "IOL_MCP_REFRESH_TOKEN": tok.get("refresh_token", refresh)}
        _tokens.update(new)
        _last_refresh = time.time()
        if ENV_FILE.exists():
            lines = [l for l in ENV_FILE.read_text().splitlines()
                     if not l.startswith(("IOL_MCP_ACCESS_TOKEN=", "IOL_MCP_REFRESH_TOKEN="))]
            lines += [f"{k}={v}" for k, v in new.items()]
            ENV_FILE.write_text("\n".join(lines) + "\n")
        else:  # no .env (Render): keep os.environ in step so _env() never returns the rotated-out token
            os.environ.update(new)
        _save_to_render(new)
        return True


def _expires_at(token: str) -> float:
    try:
        payload = token.split(".")[1]
        return float(json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))["exp"])
    except Exception:  # noqa: BLE001 - unknown format: assume valid
        return time.time() + 3600


@asynccontextmanager
async def session():
    """Open an initialized MCP session to IOL (refreshes the token ~2 min before it expires)."""
    tok = token("IOL_MCP_ACCESS_TOKEN")
    if (not tok or _expires_at(tok) - time.time() < 120) and refresh_access_token():
        tok = token("IOL_MCP_ACCESS_TOKEN")
    if not tok:
        raise RuntimeError("No IOL token: run `.venv/bin/python iol_login.py` first.")
    if _expires_at(tok) <= time.time():
        raise RuntimeError("IOL token expired and refresh is cooling down")  # don't hit IOL with a dead token
    global _sem
    if _sem is None:
        _sem = asyncio.Semaphore(2)
    async with _sem:
        async with _open(tok) as s:
            yield s


@asynccontextmanager
async def _open(tok: str):
    client = httpx2.AsyncClient(headers={"Authorization": f"Bearer {tok}", "User-Agent": UA},
                                timeout=httpx2.Timeout(60, read=120))
    async with client, streamable_http_client(MCP_URL, http_client=client) as streams:
        read, write = streams[0], streams[1]
        async with ClientSession(read, write) as s:
            await s.initialize()
            yield s


def result_to_python(result) -> object:
    """Turn an MCP CallToolResult into plain JSON-able data."""
    if getattr(result, "structured_content", None):
        return result.structured_content
    texts = [c.text for c in result.content if getattr(c, "type", "") == "text"]
    joined = "\n".join(texts)
    try:
        return json.loads(joined)
    except (ValueError, TypeError):
        return {"text": joined, "is_error": bool(getattr(result, "is_error", False))}


async def call(name: str, args: dict | None = None) -> object:
    """One-shot tool call (opens its own session; retries once after refreshing the token)."""
    for attempt in range(2):
        try:
            async with session() as s:
                return result_to_python(await s.call_tool(name, args or {}))
        except Exception as e:  # noqa: BLE001 - surface auth problems as a refresh attempt
            if attempt == 0 and refresh_access_token():  # e.g. token revoked/expired mid-call
                continue
            raise
