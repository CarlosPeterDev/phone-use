"""A stand-in for an OpenAI-compatible provider, so the emulator test can drive the real agent without a key.

It opens Settings, taps the network entry (which must ask for approval), then reports success only if
the screen that came back shows that page.
"""
import json
import re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


def call(name, args):
    return {"choices": [{"message": {"role": "assistant", "content": f"Next: {name}.", "tool_calls": [
        {"id": f"c-{name}", "type": "function", "function": {"name": name, "arguments": json.dumps(args)}}]}}],
        "usage": {"prompt_tokens": 100, "completion_tokens": 20}}


def tools_scenario(messages, results):
    """Checks the extra tools through the real agent: time, phone info, notes, and the guarded web fetch."""
    steps = ["get_time", "phone_info", "save_note"]
    if len(results) < 3:
        name = steps[len(results)]
        return call(name, {"note": "checked time and phone"} if name == "save_note" else {})
    time_ok = bool(re.search(r"20\d\d", results[0]))
    info_ok = bool(re.search(r"(?i)storage|battery", results[1]))
    note_ok = "Saved" in results[2]
    if len(results) == 3:
        # Plain http and a private address must be refused before any approval is even asked.
        return call("fetch_url", {"url": "http://127.0.0.1/secret"})
    refused = bool(re.search(r"(?i)https|not allowed|public|refus", results[3]))
    ok = time_ok and info_ok and note_ok and refused
    return call("finish", {"success": ok, "report": f"time={time_ok} info={info_ok} note={note_ok} refused={refused}"})


def decide(messages):
    results = [m["content"] for m in messages if m["role"] == "tool"]
    first_user = next((m["content"] for m in messages if m["role"] == "user" and isinstance(m["content"], str)), "")
    if "TOOLS-CHECK" in first_user:
        return tools_scenario(messages, results)
    if not results:
        return call("open_app", {"package": "com.android.settings"})
    last = results[-1]
    if len(results) == 1:
        found = re.search(r'^(\d+) \S+ "[^"\n]*Network[^"\n]*".*tap', last, re.M)
        if not found:
            return call("finish", {"success": False, "report": "No network entry on screen: " + last[:600]})
        return call("tap", {"element": int(found.group(1))})
    ok = bool(re.search(r"Internet|SIMs|Airplane|Hotspot|VPN", last))
    return call("finish", {"success": ok, "report": "Opened the network settings page and saw its entries."
                           if ok else "The page did not appear: " + last[:600]})


class Handler(BaseHTTPRequestHandler):
    def reply(self, body):
        data = json.dumps(body).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        self.reply({"data": [{"id": "mock-model"}]})

    def do_POST(self):
        request = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        self.reply(decide(request["messages"]))


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
