"""Thin async client for the IOL MCP server (streamable HTTP + OAuth bearer token)."""
import base64
import json
import os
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


def _env(name: str) -> str:
    load_dotenv(ENV_FILE, override=True)
    return os.environ.get(name, "")


def refresh_access_token() -> bool:
    """Use the refresh token to get a new access token; returns True on success."""
    refresh, client_id = _env("IOL_MCP_REFRESH_TOKEN"), _env("IOL_MCP_CLIENT_ID")
    if not refresh or not client_id:
        return False
    r = httpx2.post(f"{MCP_URL}/token", headers={"User-Agent": UA, "Accept": "application/json"}, data={
        "grant_type": "refresh_token", "refresh_token": refresh, "client_id": client_id, "resource": MCP_URL})
    if r.status_code != 200:
        return False
    tok = r.json()
    lines = [l for l in ENV_FILE.read_text().splitlines()
             if not l.startswith(("IOL_MCP_ACCESS_TOKEN=", "IOL_MCP_REFRESH_TOKEN="))]
    lines += [f"IOL_MCP_ACCESS_TOKEN={tok['access_token']}",
              f"IOL_MCP_REFRESH_TOKEN={tok.get('refresh_token', refresh)}"]
    ENV_FILE.write_text("\n".join(lines) + "\n")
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
    token = _env("IOL_MCP_ACCESS_TOKEN")
    if token and _expires_at(token) - time.time() < 120 and refresh_access_token():
        token = _env("IOL_MCP_ACCESS_TOKEN")
    if not token:
        raise RuntimeError("No IOL token: run `.venv/bin/python iol_login.py` first.")
    client = httpx2.AsyncClient(headers={"Authorization": f"Bearer {token}", "User-Agent": UA},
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
