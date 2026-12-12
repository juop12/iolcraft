"""One-time IOL MCP login (OAuth 2.1 + PKCE, dynamic client registration).

Run:  .venv/bin/python iol_login.py
A browser opens: log in with the TEAM'S HACKATHON (simulator) IOL account.
Tokens are written to backend/.env (gitignored). Nothing is printed.
"""
import base64
import hashlib
import http.server
import json
import secrets
import threading
import urllib.parse
import urllib.request
import webbrowser
from pathlib import Path

ISSUER = "https://mcp.invertironline.com"
PORT = 8765
REDIRECT_URI = f"http://localhost:{PORT}/callback"
ENV_FILE = Path(__file__).with_name(".env")
UA = {"User-Agent": "IOLCraft/0.1 (HackaIOL hackathon)"}


def post(url, data, as_json=False):
    body = json.dumps(data).encode() if as_json else urllib.parse.urlencode(data).encode()
    req = urllib.request.Request(url, data=body, headers={
        "Content-Type": "application/json" if as_json else "application/x-www-form-urlencoded",
        "Accept": "application/json", **UA})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def set_env(values: dict):
    lines = ENV_FILE.read_text().splitlines() if ENV_FILE.exists() else []
    keep = [l for l in lines if l.split("=", 1)[0] not in values]
    keep += [f"{k}={v}" for k, v in values.items()]
    ENV_FILE.write_text("\n".join(keep) + "\n")
    ENV_FILE.chmod(0o600)


def main():
    meta = json.load(urllib.request.urlopen(urllib.request.Request(
        f"{ISSUER}/.well-known/oauth-authorization-server", headers=UA), timeout=30))
    client = post(meta["registration_endpoint"], {
        "client_name": "IOL Craft (HackaIOL)",
        "redirect_uris": [REDIRECT_URI],
        "grant_types": ["authorization_code", "refresh_token"],
        "response_types": ["code"],
        "token_endpoint_auth_method": "none",
    }, as_json=True)
    client_id = client["client_id"]

    verifier = secrets.token_urlsafe(64)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    state = secrets.token_urlsafe(16)
    params = {"response_type": "code", "client_id": client_id, "redirect_uri": REDIRECT_URI,
              "code_challenge": challenge, "code_challenge_method": "S256", "state": state,
              "resource": ISSUER}
    auth_url = meta["authorization_endpoint"] + "?" + urllib.parse.urlencode(params)

    result = {}

    class Handler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            q = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
            if not self.path.startswith("/callback"):
                self.send_response(404); self.end_headers(); return
            result.update({k: v[0] for k, v in q.items()})
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.end_headers()
            ok = "code" in result and result.get("state") == state
            self.wfile.write(("<h2>IOL Craft: login OK, you can close this tab.</h2>" if ok
                              else "<h2>IOL Craft: login failed. Check the terminal.</h2>").encode())
            threading.Thread(target=self.server.shutdown).start()

        def log_message(self, format, *args):
            pass

    server = http.server.HTTPServer(("localhost", PORT), Handler)
    print("Opening the browser. Log in with the TEAM'S HACKATHON (simulator) IOL account.")
    print("If it doesn't open, visit:\n" + auth_url)
    webbrowser.open(auth_url)
    server.serve_forever()

    if result.get("state") != state or "code" not in result:
        raise SystemExit(f"Login failed: {result.get('error')} {result.get('error_description', '')}")

    tokens = post(meta["token_endpoint"], {
        "grant_type": "authorization_code", "code": result["code"], "redirect_uri": REDIRECT_URI,
        "client_id": client_id, "code_verifier": verifier, "resource": ISSUER})
    set_env({"IOL_MCP_CLIENT_ID": client_id,
             "IOL_MCP_ACCESS_TOKEN": tokens["access_token"],
             "IOL_MCP_REFRESH_TOKEN": tokens.get("refresh_token", "")})
    print(f"Saved tokens to {ENV_FILE} (expires_in={tokens.get('expires_in')}s). Done.")


if __name__ == "__main__":
    main()
