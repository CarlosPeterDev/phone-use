"""Runs against the development build on an emulator: links with OAuth like a web client, drives the phone
through MCP, then does the same handshake through a real Quick Tunnel. Writes out/result.txt."""
import base64, hashlib, json, os, re, secrets, subprocess, sys, threading, time, urllib.error, urllib.parse, urllib.request

from xml.etree import ElementTree

PKG = "dev.carlospeter.phoneuse.dev"
SERVICE = PKG + "/dev.carlospeter.phoneuse.ScreenService"
PASSWORD = "emulator-test-password"
results = []
os.makedirs("out/screenshots", exist_ok=True)


def adb(*args, binary=False):
    p = subprocess.run(["adb", *args], capture_output=True, check=False, timeout=120)
    return p.stdout if binary else p.stdout.decode(errors="replace")


def check(ok, name, detail=""):
    results.append(f"{'PASS' if ok else 'FAIL'}  {name} {detail}".rstrip())
    print(results[-1], flush=True)
    open("out/result.txt", "w").write("\n".join(results) + "\n")


def send(extra):
    adb("shell", f"am broadcast -a dev.carlospeter.phoneuse.TEST -p {PKG} {extra}")


def status():
    send("")
    time.sleep(1.5)
    lines = re.findall(r"status=running:(\S+) port:(\d+) url:(\S+) token:(\S+) a11y:(\S+) reached:(\S+)", adb("logcat", "-d", "-s", "PhoneUseTest:I"))
    return dict(zip(("running", "port", "url", "token", "a11y", "reached"), lines[-1])) if lines else {}


def shot(name, screen=None, wait=3):
    if screen:
        adb("shell", "am", "start", "-n", PKG + "/dev.carlospeter.phoneuse.MainActivity", "--es", "screen", screen)
    time.sleep(wait)
    open(f"out/screenshots/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *a, **k):
        return None


opener = urllib.request.build_opener(NoRedirect)


def http(url, data=None, headers=None, form=False):
    headers = dict(headers or {})
    headers.setdefault("User-Agent", "phoneuse-e2e")
    if data is not None:
        headers["Content-Type"] = "application/x-www-form-urlencoded" if form else "application/json"
        data = (urllib.parse.urlencode(data) if form else json.dumps(data)).encode()
    try:
        with opener.open(urllib.request.Request(url, data=data, headers=headers), timeout=45) as r:
            return r.status, dict(r.headers), r.read().decode()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read().decode()


def link(base):
    """The same steps a cloud web client takes: challenge, discovery, registration, consent, token."""
    code, headers, _ = http(base + "/mcp", {})
    check(code == 401 and "resource_metadata" in str(headers), "unauthenticated request is challenged")
    check(http(base + "/.well-known/oauth-authorization-server")[0] == 200, "discovery")
    redirect = "https://oauth-redirect.googleusercontent.com/r/test"
    code, _, body = http(base + "/register", {"client_name": "E2E", "redirect_uris": [redirect], "token_endpoint_auth_method": "client_secret_post"})
    check(code == 201, "dynamic registration", str(code))
    client = json.loads(body)
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
    query = urllib.parse.urlencode({"response_type": "code", "client_id": client["client_id"], "redirect_uri": redirect,
                                    "code_challenge": challenge, "code_challenge_method": "S256", "state": "s1"})
    code, _, page = http(base + "/authorize?" + query)
    open("out/consent.html", "w").write(page)
    req = re.search(r'name=req value="([^"]+)"', page).group(1)
    csrf = re.search(r'name=csrf value="([^"]+)"', page).group(1)
    code, headers, _ = http(base + "/authorize", {"req": req, "csrf": csrf, "password": PASSWORD}, form=True)
    location = headers.get("Location") or headers.get("location") or ""
    check(code == 302 and "code=" in location, "password consent redirects", str(code))
    auth = urllib.parse.parse_qs(urllib.parse.urlparse(location).query)["code"][0]
    code, _, body = http(base + "/token", {"grant_type": "authorization_code", "code": auth, "code_verifier": verifier,
                                           "client_id": client["client_id"], "client_secret": client["client_secret"]}, form=True)
    check(code == 200, "token exchange", str(code))
    return json.loads(body)["access_token"]


class Client:
    def __init__(self, base, token):
        self.base, self.headers, self.n = base, {"Authorization": "Bearer " + token, "Accept": "application/json, text/event-stream"}, 0
        code, headers, _ = self.raw("initialize", {"protocolVersion": "2025-11-25", "clientInfo": {"name": "e2e"}})
        check(code == 200, "initialize", str(code))
        self.headers["Mcp-Session-Id"] = headers.get("Mcp-Session-Id") or headers.get("mcp-session-id") or ""

    def raw(self, method, params):
        self.n += 1
        return http(self.base + "/mcp", {"jsonrpc": "2.0", "id": self.n, "method": method, "params": params}, self.headers)

    def call(self, name, **arguments):
        _, _, body = self.raw("tools/call", {"name": "phone", "arguments": {"action": name, **arguments}})
        result = json.loads(body).get("result")
        if result is None:
            return True, body, None
        image = next((c["data"] for c in result["content"] if c["type"] == "image"), None)
        return result.get("isError", False), result["content"][0]["text"], image


def find_colour(rgb):
    """Centre of the pixels of one exact colour, read from a raw screen capture."""
    raw = adb("exec-out", "screencap", binary=True)
    w, h = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    start = len(raw) - w * h * 4
    hits = [(x, y) for y in range(0, h, 4) for x in range(0, w, 4) if tuple(raw[start + (y * w + x) * 4:start + (y * w + x) * 4 + 3]) == rgb]
    return (sum(p[0] for p in hits) // len(hits), sum(p[1] for p in hits) // len(hits)) if len(hits) > 50 else None


def ui_tap(text):
    """Taps the first control showing [text]. Only used before screen control is on, because uiautomator replaces services."""
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    xml = adb("shell", "cat", "/sdcard/ui.xml")
    found = re.search(r'(?:text|content-desc)="' + text + r'"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not found:
        return False
    x1, y1, x2, y2 = map(int, found.groups())
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    time.sleep(2.5)
    return True


def system_page(name, action, *extra):
    adb("shell", "am", "force-stop", "com.android.settings")
    adb("shell", "am", "start", "-a", action, *extra)
    shot("tut_" + name, wait=4)


def tutorial_pictures():
    """Android's own pages that the in-app tutorials show."""
    system_page("accessibility", "android.settings.ACCESSIBILITY_SETTINGS")
    if ui_tap("Phone Use"):
        shot("tut_switch", wait=1)
        if ui_tap("Use Phone Use"):
            shot("tut_confirm", wait=1)
    system_page("files", "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION", "-d", "package:" + PKG)
    system_page("notifications", "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
    adb("shell", "am", "force-stop", "com.android.settings")
    adb("shell", "input", "keyevent", "KEYCODE_HOME")


def approval(mcp):
    """A press inside system settings must wait for the owner: unanswered means no, Allow lets it through."""
    for answer in (False, True):
        element = fresh_settings_element(mcp)
        out = []
        t = threading.Thread(target=lambda: out.append(mcp.call("tap", element=element)))
        t.start()
        time.sleep(4)
        shot("approval", wait=0)
        if answer:
            where = find_colour((90, 105, 230))
            check(where is not None, "Allow button is on screen")
            if where:
                adb("shell", "input", "tap", str(where[0]), str(where[1]))
        t.join(60)
        err, text = out[0][0], out[0][1]
        if answer:
            check(not err, "Allow lets the press through", text[:60])
        else:
            check(err and "denied" in text, "an unanswered request is denied", text[:60])
    mcp.call("key", key="home")


def fresh_settings_element(mcp):
    """The first control on Settings' main page, never a leftover search page."""
    screen = ""
    for _ in range(3):
        for package in ("com.android.settings", "com.google.android.settings.intelligence", "com.android.settings.intelligence"):
            adb("shell", "am", "force-stop", package)
        mcp.call("press_key", key="home")
        mcp.call("open_app", app="Settings")
        time.sleep(5)
        screen = mcp.call("get_screen")[1]
        # The profile picture and search box lead out of Settings, which would break the next round.
        rows = [line for line in screen.splitlines()
                if " clickable" in line and "Profile picture" not in line and "Search" not in line]
        rows.sort(key=lambda line: "Network" not in line)
        found = next(filter(None, (re.search(r"\[(\d+)\]", line) for line in rows)), None)
        if "(com.android.settings)" in screen and found:
            return int(found.group(1))
    check(False, "Settings main page is readable", screen[:300].replace("\n", " | "))
    raise SystemExit(1)


def always_allow(mcp):
    element = fresh_settings_element(mcp)
    out = []
    t = threading.Thread(target=lambda: out.append(mcp.call("tap", element=element)))
    t.start()
    time.sleep(4)
    shot("approval", wait=0)
    where = find_colour((35, 120, 100))
    check(where is not None, "Always allow button is on screen")
    if where:
        adb("shell", "input", "tap", str(where[0]), str(where[1]))
    t.join(60)
    check(not out[0][0], "Always allow lets the press through", out[0][1][:60])
    element = fresh_settings_element(mcp)
    start = time.time()
    err, text, _ = mcp.call("tap", element=element)
    check(not err and time.time() - start < 8, "the next press does not ask", text[:60])
    shot("settings-allowed", "settings")
    adb("shell", "input", "swipe", "500", "1900", "500", "700", "300")
    shot("tut_settings", wait=2)
    mcp.call("key", key="home")


def full_control(mcp, apk):
    err, text, _ = mcp.call("linux", command="id")
    check(err and "full_control_off" in text, "Linux is off until full control is on", text[:60])
    if API >= 30:
        adb("shell", "appops", "set", PKG, "MANAGE_EXTERNAL_STORAGE", "allow")
    else:
        adb("shell", "pm", "grant", PKG, "android.permission.READ_EXTERNAL_STORAGE")
        adb("shell", "pm", "grant", PKG, "android.permission.WRITE_EXTERNAL_STORAGE")
    adb("shell", "appops", "set", PKG, "REQUEST_INSTALL_PACKAGES", "allow")
    send("--es full yes")
    time.sleep(3)
    check(not mcp.call("write_file", path="Download/pu/a.txt", content="hello")[0], "write a file")
    check(not mcp.call("move", path="Download/pu/a.txt", to="Download/pu/sorted/b.txt")[0], "move into a new folder")
    check(mcp.call("read_file", path="/sdcard/Download/pu/sorted/b.txt")[1] == "hello", "read it back")
    check("sorted/" in mcp.call("list_files", path="Download/pu")[1], "list")
    check(mcp.call("read_file", path="../../data/data")[0], "cannot leave shared storage")
    err, text, _ = mcp.call("linux", command="cat /etc/alpine-release; uname -m; cat /sdcard/Download/pu/sorted/b.txt")
    check(not err and "hello" in text, "Linux runs and sees phone storage", text[:100].replace("\n", " "))
    err, text, _ = mcp.call("linux", command="ls /data/data/" + PKG + "/shared_prefs 2>&1")
    check(err, "Linux cannot see the app's private files", text[:80].replace("\n", " "))
    err, text, _ = mcp.call("linux", command="apk add --no-cache python3 >/dev/null && python3 -c 'print(6*7)'", seconds=90)
    check(not err and "42" in text, "Linux installs a program and runs it", text[:100].replace("\n", " "))
    err, text, _ = mcp.call("linux", command="phone '{\"action\":\"device_info\"}'")
    check(not err and "Android" in text, "a Linux script controls the phone", text[:100].replace("\n", " "))
    err, text, _ = mcp.call("linux", command="sleep 30", background=True)
    check(not err and "Started job" in text, "background job", text[:60])
    text = mcp.call("job", job=1, stop=True)[1]
    check("ended" in text, "stop the job", text[:80].replace("\n", " "))
    # Linux runs without asking, but not when it would delete in the phone's storage. Unanswered means no.
    err, text, _ = mcp.call("linux", command="rm -rf /sdcard/Download/pu/sorted")
    check(err and "denied" in text, "a Linux delete in storage asks first", text[:80].replace("\n", " "))
    check(mcp.call("read_file", path="Download/pu/sorted/b.txt")[1] == "hello", "and nothing was deleted")
    adb("push", "dist/" + apk, "/sdcard/Download/pu/app.apk")
    out = []
    t = threading.Thread(target=lambda: out.append(mcp.call("install_app", path="Download/pu/app.apk")))
    t.start()
    time.sleep(4)
    where = find_colour((90, 105, 230))
    if where:
        adb("shell", "input", "tap", str(where[0]), str(where[1]))
    t.join(60)
    time.sleep(3)
    shot("installer", wait=0)
    check(where is not None and not out[0][0] and "packageinstaller" in adb("shell", "dumpsys", "window"), "the installer opens after Allow", out[0][1][:60])
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    mcp.call("key", key="home")


def owner_unlocks():
    """What the owner does at the lock screen. Only the test knows this emulator's PIN; the app never does."""
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    time.sleep(1)
    adb("shell", "wm", "dismiss-keyguard")
    time.sleep(1.5)
    adb("shell", "input", "text", "1234")
    adb("shell", "input", "keyevent", "66")
    time.sleep(2)


def has(mcp, name, action, expect="", error=False, **arguments):
    err, text, _ = mcp.call(action, **arguments)
    check(err == error and expect in text, name, text[:90].replace("\n", " "))
    return text


def element_of(screen, pattern):
    found = re.search(r"\[(\d+)\][^\n]*(?:" + pattern + ")", screen)
    return int(found.group(1)) if found else None


def more_actions(mcp):
    send("--es ask no")
    # Earlier checks leave Settings on its search page; start it afresh.
    for package in ("com.android.settings", "com.google.android.settings.intelligence", "com.android.settings.intelligence"):
        adb("shell", "am", "force-stop", package)
    mcp.call("press_key", key="home")
    for action, arguments in (
        ("double_tap", {"x": 500, "y": 450}), ("long_press", {"x": 500, "y": 450}),
        ("drag_drop", {"x1": 300, "y1": 500, "x2": 700, "y2": 500}), ("draw_path", {"points": "200,300 500,500 800,300"}),
        ("multi_touch", {"points": "400,400 300,300; 600,600 700,700"}), ("scroll", {"direction": "down"}),
        ("scroll", {"direction": "up"}),
    ):
        has(mcp, action, action, **arguments)
        mcp.call("press_key", key="home")
    mcp.call("open_app", app="Settings")
    has(mcp, "wait_for_app", "wait_for_app", "in front", app="Settings")
    has(mcp, "get_foreground_app", "get_foreground_app", "com.android.settings")
    time.sleep(3)
    screen = mcp.call("get_screen")[1]
    has(mcp, "get_element_details", "get_element_details", "bounds:", element=1)
    search = element_of(screen, "[Ss]earch")
    if search:
        mcp.call("tap", element=search)
        time.sleep(3)
    screen = mcp.call("get_screen")[1]
    field = element_of(screen, "editable")
    if not field:
        adb("shell", "am", "start", "-a", "android.settings.APP_SEARCH_SETTINGS")
        time.sleep(3)
        screen = mcp.call("get_screen")[1]
        field = element_of(screen, "editable")
    check(field is not None, "a text field to type in", "" if field else screen[:400].replace("\n", " | "))
    if field:
        has(mcp, "type", "type", element=field, text="batt")
        mcp.call("get_screen")
        has(mcp, "append_text", "append_text", text="ery")
        has(mcp, "appended text is on screen", "wait_for_text", "on screen", text="battery", timeout=5)
        mcp.call("get_screen")
        has(mcp, "select_text", "select_text", "Selected")
        has(mcp, "wait_for_element", "wait_for_element", "Found element", query="battery", timeout=5)
        mcp.call("get_screen")
        has(mcp, "clear_text", "clear_text", "Cleared")
    has(mcp, "waiting for absent text times out", "wait_for_text", "timeout", error=True, text="zzqqnothing", timeout=2)
    out = []
    t = threading.Thread(target=lambda: out.append(mcp.call("wait_for_screen_change", timeout=20)))
    t.start()
    time.sleep(2)
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    t.join(40)
    check(bool(out) and not out[0][0], "wait_for_screen_change")
    has(mcp, "app_info", "app_info", "version", app="Settings")
    has(mcp, "open_app_settings", "open_app_settings", "Opened", app="Settings")
    has(mcp, "open_notification_shade", "open_notification_shade")
    mcp.call("press_key", key="back")
    has(mcp, "open_quick_settings", "open_quick_settings")
    mcp.call("press_key", key="home")
    has(mcp, "volume_control", "volume_control", "media volume is", level=40)
    has(mcp, "volume keys", "press_key", key="volume_up")
    has(mcp, "brightness needs permission", "brightness_control", "not_allowed", error=True, level=50)
    adb("shell", "appops", "set", PKG, "WRITE_SETTINGS", "allow")
    time.sleep(1)
    has(mcp, "brightness_control", "brightness_control", "Brightness is", level=50)
    has(mcp, "get_device_state", "get_device_state", "locked: false")
    has(mcp, "get_capabilities", "get_capabilities", "screen control")
    has(mcp, "get_task_status", "get_task_status", "Held until unlock: nothing")
    has(mcp, "share_content", "share_content", "share screen", text="hello from the test")
    mcp.call("press_key", key="back")
    err, text, _ = mcp.call("get_clipboard")
    check(not err or "unsupported" in text, "get_clipboard answers or says why not", text[:90])
    has(mcp, "notifications need access first", "get_notifications", "no_notification_access", error=True)
    adb("shell", "cmd", "notification", "allow_listener", PKG + "/dev.carlospeter.phoneuse.PhoneNotifications")
    adb("shell", "cmd notification post -t 'E2E title' e2e 'Your code is 482913'")
    time.sleep(3)
    # Android 15 itself withholds notifications that carry codes from apps like this one.
    text = has(mcp, "get_notifications", "get_notifications", "Shell" if API >= 35 else "E2E title")
    check("482913" not in text, "one-time codes are hidden")
    if API >= 35:
        adb("shell", "cmd notification post -t 'E2E title' plain 'Nothing secret here'")
        time.sleep(3)
        text = has(mcp, "get_notifications (ordinary)", "get_notifications", "E2E title")
    number = re.search(r"^(\d+)\.[^\n]*E2E title", text, re.M)
    if number:
        has(mcp, "notification_action dismiss", "notification_action", "Done", id=int(number.group(1)), op="dismiss")
        time.sleep(2)
        check("E2E title" not in mcp.call("get_notifications")[1], "the notification is gone")
    # The words and the digits are separate lines in the shade, so neither alone says it is a code.
    adb("shell", "cmd notification post -t 'Verification code' split '915372'")
    time.sleep(3)
    mcp.call("open_notification_shade")
    time.sleep(2)
    err, text, _ = mcp.call("get_screen")
    check(not err and "Verification code" in text and "915372" not in text,
          "a code on its own notification line is hidden", text[:200].replace("\n", " "))
    mcp.call("press_key", key="back")
    has(mcp, "run_sequence", "run_sequence", "Step 2 get_foreground_app",
        steps=[{"action": "press_key", "key": "home"}, {"action": "get_foreground_app"}])
    send("--es ask yes")
    mcp.call("press_key", key="home")


def locking(mcp):
    for package in ("com.android.settings", "com.google.android.settings.intelligence", "com.android.settings.intelligence"):
        adb("shell", "am", "force-stop", package)
    adb("shell", "locksettings", "set-pin", "1234")
    mcp.call("press_key", key="home")
    has(mcp, "lock_device", "lock_device", "Locked", )
    has(mcp, "lock detected", "get_device_state", "locked: true")
    has(mcp, "screen actions are held while locked", "open_app", "device_locked", error=True, app="Settings")
    has(mcp, "work is held", "get_task_status", "Held until unlock: open_app")
    has(mcp, "unlock_device only asks", "unlock_device", "user_action_required")
    check("Unlock your phone" in adb("shell", "dumpsys", "notification", "--noredact"), "unlock notification posted")
    has(mcp, "wait_for_unlock times out", "wait_for_unlock", "timeout", error=True, timeout=3)
    out = []
    t = threading.Thread(target=lambda: out.append(mcp.call("wait_for_unlock", timeout=45)))
    t.start()
    time.sleep(3)
    check(not out, "still waiting while locked")
    owner_unlocks()
    t.join(60)
    check(bool(out) and not out[0][0] and "Resumed" in out[0][1], "the held action resumes after unlock", out[0][1][:90].replace("\n", " ") if out else "")
    time.sleep(2)
    has(mcp, "the resumed action really ran", "get_foreground_app", "com.android.settings")

    mcp.call("lock_device")
    mcp.call("open_app", app="Settings")
    out = []
    t = threading.Thread(target=lambda: out.append(mcp.call("wait_for_unlock", timeout=45)))
    t.start()
    time.sleep(2)
    http(mcp.base + "/mcp", {"jsonrpc": "2.0", "method": "notifications/cancelled", "params": {}}, mcp.headers)
    t.join(30)
    check(bool(out) and "cancelled" in out[0][1], "cancellation", out[0][1][:90] if out else "")
    has(mcp, "cancelled work is dropped", "get_task_status", "Held until unlock: nothing")
    owner_unlocks()

    adb("logcat", "-c")
    send("--es locktest yes")
    time.sleep(2)
    adb("shell", "input", "keyevent", "KEYCODE_SLEEP")
    time.sleep(5)
    owner_unlocks()
    time.sleep(3)
    send("")
    time.sleep(2)
    steps = re.findall(r"locktest=(\S+)", adb("logcat", "-d", "-s", "PhoneUseTest:I"))
    check(bool(steps) and steps[-1] == "PASSED", "Test Lock Recovery passes", steps[-1] if steps else "no status")
    shot("lock-recovery", "lock")
    adb("shell", "locksettings", "clear", "--old", "1234")


def new_features(mcp):
    """Change reports, the task plan, Never rules, and honest answers when Wireless debugging is absent."""
    tool = json.loads(mcp.raw("tools/list", {})[2])["result"]["tools"][0]
    check(tool["title"] == "Phone Use", "the tool is called Phone Use", tool["title"])
    mcp.call("press_key", key="home")
    # Start Settings at its first page, which always has something to scroll.
    adb("shell", "am", "force-stop", "com.android.settings")
    adb("shell", "am", "force-stop", "com.google.android.settings.intelligence")
    text = has(mcp, "open_app says what is in front", "open_app", "front", app="Settings")
    time.sleep(2)
    mcp.call("get_screen")
    has(mcp, "an action reports the change", "scroll", "The screen changed", direction="down")
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(2)
    has(mcp, "a touch on a changed screen is stopped", "tap", "screen_changed", error=True, x=500, y=500)
    mcp.call("press_key", key="home")
    mcp.call("open_app", app="Settings")
    time.sleep(2)
    began = time.time()
    has(mcp, "timed steps run in order", "run_sequence", "Step 2 scroll", steps=[
        {"action": "scroll", "direction": "down", "delay_ms": 1500}, {"action": "scroll", "direction": "up"}])
    check(time.time() - began >= 1.5, "the step delay is waited", time.time() - began)
    has(mcp, "a bad delay is refused", "run_sequence", "delay_ms", error=True,
        steps=[{"action": "scroll", "direction": "down", "delay_ms": 999999}])
    has(mcp, "the AI can say the task is finished", "report", "owner has been told", status="completed", summary="Tried the steps")
    time.sleep(2)
    check("Task finished" in adb("shell", "dumpsys", "notification", "--noredact"), "the finished notification is posted")
    has(mcp, "task plan is saved", "task_context", "Goal: Try the plan", goal="Try the plan", remaining="one; two")
    has(mcp, "task plan is remembered", "get_task_status", "Remaining: one; two")
    send("--es rule delete:NEVER")
    time.sleep(1)
    mcp.call("write_file", path="Download/pu/keep.txt", content="x")
    has(mcp, "Never stops an action without asking", "delete", "never_allowed", error=True, path="Download/pu/keep.txt")
    send("--es rule delete:none")
    has(mcp, "help lists the actions", "help", "run_sequence")
    has(mcp, "an unknown action returns the help", "click", "How to work", error=True)
    has(mcp, "adb reports why not", "adb", "not allowed by the owner" if API >= 30 else "Android 11", op="status")
    has(mcp, "virtual display reports why not", "virtual_display", "Wireless debugging" if API >= 31 else "Android 12", op="status")
    if API >= 31:
        mcp.call("press_key", key="home")
        time.sleep(2)
        virtual_display(mcp)
    mcp.call("press_key", key="home")


def virtual_display(mcp):
    """The real helper, started as shell the way the paired connection starts it."""
    send("--es adb yes --es ask no --es screenshots yes")
    adb("logcat", "-c")
    send("--es helper yes")
    time.sleep(2)
    command = re.findall(r"helper=(CLASSPATH=.*?echo started)", adb("logcat", "-d", "-s", "PhoneUseTest:I"))
    check(bool(command), "helper command is ready")
    if not command:
        return
    adb("shell", command[-1])
    time.sleep(5)
    has(mcp, "open an app on the virtual display", "open_app", "Virtual display", app="Settings", display="virtual")
    time.sleep(4)
    has(mcp, "read the virtual display", "get_screen", ".settings", display="virtual")
    err, text, image = mcp.call("screenshot", display="virtual")
    check(not err and bool(image), "screenshot of the virtual display", text[:80])
    if image:
        open("out/screenshots/virtual.jpg", "wb").write(base64.b64decode(image))
    has(mcp, "scroll the virtual display", "scroll", "Scrolled", direction="down", display="virtual")
    floating_window(mcp)
    has(mcp, "the phone's own screen stayed where it was", "get_foreground_app", "launcher")
    screen_choice(mcp)
    shot("virtual-viewer", "virtual")
    has(mcp, "close the virtual display", "virtual_display", "Closed", op="close")
    send("--es adb no --es ask yes")


def window():
    adb("logcat", "-c")
    send("--es float yes")
    value = logged("float", 15)
    return None if value in ("", "none") else [int(n) for n in value.split(",")]


def floating_window(mcp):
    """The owner sees the virtual display over other apps, can close that window, and the AI carries on."""
    time.sleep(2)
    found = window()
    check(bool(found) and found[2] > 100 and found[3] > 100, "the floating window is up while the AI uses the virtual display", str(found))
    if not found:
        return
    shot("floating-window", wait=1)
    err, text, _ = mcp.call("get_screen")
    check(not err and "AI screen" not in text, "the window is not mistaken for the phone's screen", text[:80].replace("\n", " "))
    # A swipe right through the window, meant for the phone behind it.
    x, y = found[0] + found[2] // 2, found[1] + found[3] // 2
    width, height = [int(n) for n in re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1]]
    has(mcp, "a phone touch passes where the window is", "swipe", x1=x * 1000 // width, y1=y * 1000 // height, x2=x * 1000 // width, y2=200)
    check(bool(window()), "the window returns after the touch")
    mcp.call("press_key", key="home")
    # Bigger is the last button under the picture, smaller the one before it.
    density = int(re.findall(r"\d+", adb("shell", "wm", "density"))[-1]) / 160

    def button(box, eighths):
        adb("shell", "input", "tap", str(box[0] + box[2] * eighths // 8), str(box[1] + box[3] - int(22 * density)))
        time.sleep(2)
        return window() or box

    found = window() or found
    bigger = button(found, 7)
    check(bigger[2] > found[2], "the owner can make the floating window bigger", f"{found[2]} to {bigger[2]}")
    shot("floating-window-bigger", wait=1)
    found = button(bigger, 5)
    check(found[2] < bigger[2], "and smaller again", f"{bigger[2]} to {found[2]}")
    has(mcp, "a second app opens on the virtual display", "open_app", "Open on this screen", app="Clock", display="virtual")
    time.sleep(3)
    has(mcp, "both apps are listed", "virtual_display", "com.android.settings", op="apps")
    has(mcp, "switching back to the first app", "open_app", "Opened Settings", app="Settings", display="virtual")
    has(mcp, "which is then in front", "virtual_display", "Open on this screen: Settings", op="apps")
    # The close button is at the right end of the window's title bar.
    adb("shell", "input", "tap", str(found[0] + found[2] - int(24 * density)), str(found[1] + int(20 * density)))
    time.sleep(2)
    check(window() is None, "the owner can close the floating window")
    has(mcp, "the AI carries on after the window is closed", "scroll", "Scrolled", direction="up", display="virtual")
    check("Show AI screen" in adb("shell", "dumpsys", "notification", "--noredact"), "the notification offers to show the window again")


def screen_choice(mcp):
    send("--es choice virtual")
    time.sleep(1)
    has(mcp, "virtual only: get_screen goes to the virtual display", "get_screen", "Virtual display")
    has(mcp, "virtual only: a phone-screen action is refused", "double_tap", "owner_virtual_only", error=True, x=500, y=500)
    send("--es choice phone")
    time.sleep(1)
    has(mcp, "phone only: the virtual display is refused", "get_screen", "owner_phone_only", error=True, display="virtual")
    send("--es choice ai")


def navigation():
    """Back returns to the page the owner came from, not to the top of the tab."""
    def seen(text):
        return any(t.startswith(text) for t, _, _ in texts())

    def back():
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        time.sleep(2)

    adb("shell", "am", "force-stop", PKG)
    adb("shell", "am", "start", "-n", PKG + "/dev.carlospeter.phoneuse.MainActivity", "--es", "screen", "home")
    time.sleep(4)

    def keyboard():
        return "mInputShown=true" in adb("shell", "dumpsys", "input_method")

    check_step(tap_text("Settings", scrolls=1, exact=True), "the Settings tab opens")
    check(not keyboard(), "Settings opens without the keyboard")
    check_step(tap_text("Permissions", exact=True), "Settings opens Permissions")
    shot("permissions-levels", wait=1)
    shot("permissions-opened", wait=1)
    print("on screen:", [t for t, _, _ in texts()][:20])
    if API >= 31 and check_step(tap_text("Set up", exact=True), "Wireless debugging can be set up from Permissions"):
        shot("wireless-steps", wait=1)
        back()
        check(seen("Allow") or seen("Set up") or seen("Recommended"), "Back from Wireless debugging returns to Permissions")
    back()
    check(seen("Search settings"), "Back from Permissions returns to Settings")
    check(not keyboard(), "returning to Settings does not open the keyboard")


def looks():
    """Settings search, then the light theme and Arabic for a person to look at."""
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "am", "start", "-n", PKG + "/dev.carlospeter.phoneuse.MainActivity", "--es", "screen", "settings")
    time.sleep(3)
    check(tap_text("Search settings", scrolls=1), "the settings search field is there")
    adb("shell", "input", "text", "theme")
    time.sleep(2)
    seen = [t for t, _, _ in texts()]
    check("Look and language" in seen and "Approvals" not in seen, "settings search narrows the list", str(seen[:12]))
    shot("settings-search", wait=1)
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    adb("shell", "am", "force-stop", PKG)
    for name, extra in (("light", "--es theme light --es language en"), ("arabic", "--es theme dark --es language ar")):
        adb("shell", "am", "start", "-n", PKG + "/dev.carlospeter.phoneuse.MainActivity", "--es", "screen", "home")
        time.sleep(4)
        send(extra)
        time.sleep(1)
        for screen in ("home", "settings", "ai", "permissions", "connect", "help"):
            shot(name + "-" + screen, screen, 3)
    send("--es theme system --es language system")


def update_screens():
    body = ("# Phone Use\n\nunrelated-intro\n\n## What's New\n\nA **bold** step with a [link](https://github.com/CarlosPeterDev/phone-use).\n\n"
            "![Home](https://raw.githubusercontent.com/CarlosPeterDev/phone-use/main/app/src/main/res/drawable-nodpi/tut_home.png)\n\n"
            "## Bug Fixes\n- one\n  - nested\n\n```\ncode block\n```\n\n## Downloads\n\nunrelated-download")
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "am", "start", "-n", PKG + "/dev.carlospeter.phoneuse.MainActivity", "--es", "screen", "home")
    time.sleep(6)
    send("--es release " + base64.b64encode(body.encode()).decode())
    shot("update-prompt", wait=4)
    seen = " | ".join(t for t, _, _ in texts())
    check("What's New" in seen and "unrelated" not in seen, "the update prompt shows only the two sections", seen[:160])
    shot("whats-new", "updates", 6)
    seen = []
    for _ in range(4):
        seen += [t for t, _, _ in texts()]
        adb("shell", "input", "swipe", "500", "1600", "500", "900", "400")
        time.sleep(1)
    joined = " | ".join(seen)
    check("Fixed" in seen and "one" in joined and "unrelated" not in joined and "code block" not in joined, "the update screen shows only the two sections", joined[:200])


def texts():
    """What uiautomator sees, as (text, x, y)."""
    for attempt in range(3):
        # Remove the last dump first, so a failed one is never mistaken for the screen as it is now.
        adb("shell", "rm", "-f", "/sdcard/ui.xml")
        said = adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        xml = adb("shell", "cat", "/sdcard/ui.xml")
        if xml.startswith("<?xml"):
            break
        print("dump failed:", said.strip())
        time.sleep(2)
    found = []
    for node in ElementTree.fromstring(xml).iter("node") if xml.startswith("<?xml") else []:
        b = [int(n) for n in re.findall(r"\d+", node.get("bounds", ""))]
        if node.get("text"):
            found.append((node.get("text"), (b[0] + b[2]) // 2, (b[1] + b[3]) // 2))
    return found


def tap_text(wanted, scrolls=12, exact=False):
    for _ in range(scrolls):
        seen = texts()
        for text, x, y in seen:
            if text.lower() == wanted.lower() or (not exact and text.lower().startswith(wanted.lower())):
                adb("shell", "input", "tap", str(x), str(y))
                time.sleep(3)
                return True
        adb("shell", "input", "swipe", "500", "1600", "500", "700", "400")
        time.sleep(1)
    print("not found:", wanted, [t for t, _, _ in seen][:30])
    return False


def logged(key, wait=60):
    for _ in range(wait):
        found = re.findall(key + r"=(.*)", adb("logcat", "-d", "-s", "PhoneUseTest:I"))
        if found:
            return found[-1].strip()
        time.sleep(1)
    return ""


def allow_network():
    """Android asks once per Wi-Fi network before Wireless debugging stays on."""
    if any(t == "Allow" for t, _, _ in texts()):
        tap_text("Always allow on this network", scrolls=1, exact=True)
        tap_text("Allow", scrolls=1, exact=True)


def pairing():
    """Pairs with Android's real Wireless debugging and connects, as the owner's phone would."""
    adb("shell", "settings", "put", "global", "development_settings_enabled", "1")
    adb("shell", "settings", "put", "global", "adb_wifi_enabled", "1")
    time.sleep(3)
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(2)
    adb("shell", "am", "force-stop", "com.android.settings")
    for _ in range(3):
        print(adb("shell", "am", "start", "-W", "-a", "android.settings.APPLICATION_DEVELOPMENT_SETTINGS").strip())
        time.sleep(5)
        allow_network()
        if any("developer options" in t.lower() for t, _, _ in texts()):
            break
    tap_text("Wireless debugging")
    allow_network()
    if not any(t.startswith("Pair device") for t, _, _ in texts()):
        # Off until confirmed for this network.
        tap_text("Use wireless debugging", scrolls=1)
        allow_network()
    shot("wireless-debugging")
    if not check_step(tap_text("Pair device with pairing code", scrolls=4), "the pairing code dialog opens"):
        return
    seen = [t for t, _, _ in texts()]
    code = next((t for t in seen if re.fullmatch(r"\d{6}", t)), None)
    port = next((int(t.rsplit(":", 1)[1]) for t in seen if re.fullmatch(r"[\d.]+:\d+", t)), 0)
    if not check_step(bool(code), "a pairing code is shown " + str(seen[:12])):
        return
    adb("logcat", "-c")
    send(f"--es pair {code}")  # No port given: the app has to find it, as with the notification.
    paired = logged("paired")
    check(paired == "true", "pairing with the code, port found by the app", paired)
    if paired != "true":
        send(f"--es pair {code} --ei pairport {port}")
        time.sleep(10)
        check(logged("paired") == "true", "pairing with the port given", logged("paired"))
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(3)
    print("tls port property:", adb("shell", "getprop", "service.adb.tls.port").strip())
    open_port = adb("shell", "getprop", "service.adb.tls.port").strip()
    send("--es scan yes")
    scanned = logged("scan", 90)
    check(not open_port or open_port in scanned.split(","), "the port search finds Android's debugging port", f"{open_port} in {scanned}")
    send("--es adbtest yes")
    result = logged("adbtest")
    check(result.startswith("Connected"), "Test connection", result)
    reply = logged("adbshell")
    check(reply == "2000", "a command runs as shell", reply)
    send("--es connect yes")
    started = logged("connect", 90)
    check(started == "helper running", "the helper starts over the paired connection", started)
    free_shell()
    print(adb("logcat", "-d", "-s", "PhoneUseAdb:*"))


def free_shell():
    """The shell action through MCP, over the real pairing made above."""
    adb("shell", "am", "start", "-n", PKG + "/dev.carlospeter.phoneuse.MainActivity", "--es", "screen", "home")
    time.sleep(4)
    send("--es full yes --es adb yes --es shell no --es ask no --es session start")
    time.sleep(5)
    s = status()
    adb("forward", "tcp:8765", "tcp:" + s.get("port", "8765"))
    mcp = Client("http://127.0.0.1:8765", s.get("token", ""))
    err, text, _ = mcp.call("shell", command="id -u")
    check(err and "shell_off" in text, "the free shell is off until the owner switches it on", text[:80])
    send("--es shell yes --es rule adb-shell:ALLOW")
    send("--es rule adb-shell-destructive:ALLOW")
    time.sleep(1)

    def run(**arguments):
        err, text, _ = mcp.call("shell", **arguments)
        try:
            return json.loads(text)
        except ValueError:
            return {"error_message": text}

    r = run(command="echo out; echo err >&2; exit 3")
    check(r.get("stdout") == "out\n" and r.get("stderr") == "err\n" and r.get("exit_code") == 3, "stdout, stderr and exit code arrive separately", str(r)[:200])
    r = run(command="id -u && printf '%s' \"a'b\" | cat", verify="echo checked")
    check(r.get("stdout") == "2000\na'b" and r.get("execution_status") == "succeeded" and r.get("verification", {}).get("exit_code") == 0,
          "chaining, quoting and verification", str(r)[:200])
    r = run(command="sleep 30", seconds=2)
    check(r.get("timed_out") is True and r.get("execution_status") == "timed_out", "a command is stopped at its time limit", str(r)[:200])
    r = run(command="echo started; sleep 60", background=True, seconds=90)
    time.sleep(8)
    now = run(op="status", job=r.get("execution_id"))
    check(now.get("execution_status") == "running" and "started" in now.get("stdout", ""), "output can be read while a job runs", str(now)[:200])
    done = run(op="cancel", job=r.get("execution_id"))
    check(done.get("execution_status") == "cancelled", "a job can be cancelled", str(done)[:200])
    first = run(command="date +%s%N", request_id="once")
    again = run(command="date +%s%N", request_id="once")
    check(first.get("stdout") and first.get("stdout") == again.get("stdout"), "a repeated request does not run again")
    for command in ("input tap 1 1", "locksettings clear --old 1", "pm grant dev.carlospeter.phoneuse.dev x"):
        err, text, _ = mcp.call("shell", command=command)
        check(err and "refused" in text, "refused: " + command, text[:80])
    send("--es shell no")
    time.sleep(1)
    for op in ("status", "list"):
        err, text, _ = mcp.call("shell", op=op, job=1)
        check(err and "shell_off" in text, "saved results are closed when the shell is switched off: " + op, text[:80])
    send("--es shell yes")
    time.sleep(1)
    r = run(op="environment")
    check("sdk=" in r.get("stdout", "") and "toybox" in r.get("stdout", ""), "the shell's tools are reported", r.get("stdout", "")[:120])
    err, text, _ = mcp.call("get_capabilities", format="json")
    check(not err and json.loads(text)["capabilities"]["adb_shell"]["status"] == "available", "the capability report is structured", text[:200])
    r = run(command="sleep 60", background=True, seconds=90, request_id="outlives")
    adb("shell", "am", "force-stop", PKG)
    time.sleep(3)
    adb("shell", "am", "start", "-n", PKG + "/dev.carlospeter.phoneuse.MainActivity", "--es", "screen", "home")
    time.sleep(5)
    send("--es session start")
    time.sleep(5)
    s = status()
    adb("forward", "tcp:8765", "tcp:" + s.get("port", "8765"))
    mcp = Client("http://127.0.0.1:8765", s.get("token", ""))
    after = run(op="status", job=r.get("execution_id"))
    check(after.get("execution_status") == "interrupted", "a command cut off by the app stopping is reported, not rerun",
          str(after)[:200] + " " + mcp.call("shell", op="list")[1][:300])
    send("--es shell no --es adb no --es ask yes --es session stop")


def picked_folder():
    """The owner picks a folder in Android's own picker, then the AI works inside it."""
    adb("shell", "mkdir", "-p", "/sdcard/Documents/Picked")
    adb("shell", "echo hello > /sdcard/Documents/Picked/note.txt")
    adb("shell", "am", "start", "-n", PKG + "/dev.carlospeter.phoneuse.MainActivity", "--es", "screen", "status")
    time.sleep(4)
    if not check_step(tap_text("Add a folder", exact=True), "the folder picker opens"):
        return
    # The picker may open on Recent; go into the folder by the way it offers.
    if not any(t == "Picked" for t, _, _ in texts()):
        if not any(t == "Documents" for t, _, _ in texts()):
            adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
            ui_tap("Show roots")
            for t, x, y in texts():
                if t.startswith("sdk_") or t.startswith("Android SDK"):
                    adb("shell", "input", "tap", str(x), str(y))
                    time.sleep(3)
                    break
        tap_text("Documents", scrolls=6, exact=True)
    tap_text("Picked", scrolls=6, exact=True)
    tap_text("Use this folder", scrolls=1)
    tap_text("Allow", scrolls=1, exact=True)
    shot("picked-folder")
    send("--es full yes --es session start")
    time.sleep(5)
    s = status()
    adb("forward", "tcp:8765", "tcp:" + s.get("port", "8765"))
    mcp = Client("http://127.0.0.1:8765", s.get("token", ""))
    err, text, _ = mcp.call("picked_folders", op="folders")
    check(not err and text.strip() == "Picked", "the picked folder is listed", text[:200])
    err, text, _ = mcp.call("picked_folders", op="read", folder="Picked", path="note.txt")
    check(not err and text.strip() == "hello", "a file in it is read", text[:200])
    err, text, _ = mcp.call("picked_folders", op="write", folder="Picked", path="new.txt", content="made")
    check(not err and adb("shell", "cat", "/sdcard/Documents/Picked/new.txt") == "made", "a file is written there", text[:200])
    err, text, _ = mcp.call("picked_folders", op="read", folder="Picked", path="../note.txt")
    check(err and "blocked" in text, "a path cannot leave the picked folder", text[:200])
    send("--es session stop")


def finding(mcp):
    """Finding controls by their words, and the presses that must still be asked about."""
    send("--es rule press:com.android.settings:none")
    mcp.call("press_key", key="home")
    for package in ("com.android.settings", "com.google.android.settings.intelligence"):
        adb("shell", "am", "force-stop", package)
    mcp.call("open_app", app="Settings")
    time.sleep(3)
    has(mcp, "scroll_to finds a row further down", "scroll_to", "Found [", label="About")
    has(mcp, "a tap by label is asked about in Settings", "tap", "denied", error=True, label="About")
    mcp.call("get_screen")
    has(mcp, "a swipe too small to be one is asked about like a tap", "swipe", "denied", error=True, x1=500, y1=500, x2=502, y2=500)
    has(mcp, "a label that is not there is not guessed", "tap", "not_found", error=True, label="Zyzzyva nothing")
    has(mcp, "scroll_to says when there is no such row", "scroll_to", "was not found", error=True, label="Zyzzyva nothing")
    mcp.call("press_key", key="home")


def check_step(ok, name):
    check(ok, name)
    return ok


def main():
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    adb("shell", "settings", "put", "system", "screen_off_timeout", "600000")
    global API
    API = int(adb("shell", "getprop", "ro.build.version.sdk").strip())
    check(True, "Android API", str(API))
    apk = [f for f in os.listdir("dist") if f.endswith("-dev.apk")][0]
    print(adb("install", "-r", "dist/" + apk))
    adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    adb("logcat", "-c")
    if API == 34:
        tutorial_pictures()
    shot("intro", "home", 8)
    # A slow emulator's launcher can stop responding at first boot and cover the app.
    if any(t == "Wait" for t, _, _ in texts()):
        tap_text("Wait", scrolls=1, exact=True)
    stepped = tap_text("Next", scrolls=2, exact=True) and tap_text("Next", scrolls=4, exact=True)
    if not stepped:
        if any(t == "Wait" for t, _, _ in texts()):
            tap_text("Wait", scrolls=1, exact=True)
        adb("shell", "am", "force-stop", PKG)
        shot("intro", "home", 10)
        stepped = tap_text("Next", scrolls=2, exact=True) and tap_text("Next", scrolls=4, exact=True)
    check_step(stepped, "the intro can be stepped through")
    shot("intro-permissions", wait=1)
    send("--es onboarded yes --es password " + PASSWORD)
    time.sleep(3)
    adb("shell", "am", "force-stop", PKG)
    shot("setup", "home", 6)
    bound = False
    for _ in range(3):
        adb("shell", "settings", "put", "secure", "enabled_accessibility_services", SERVICE)
        adb("shell", "settings", "put", "secure", "accessibility_enabled", "1")
        for _ in range(10):
            time.sleep(2)
            if status().get("a11y") == "true":
                bound = True
                break
        if bound:
            break
        adb("shell", "settings", "put", "secure", "enabled_accessibility_services", '""')
    check(bound, "accessibility service connects")
    shot("ready", "home")
    send("--es session start")
    for _ in range(45):
        time.sleep(3)
        s = status()
        if s.get("url", "null") != "null":
            break
    s = status()
    check(s.get("running") == "true", "session starts", s.get("port", ""))
    public = s.get("url", "null")
    check(public != "null", "quick tunnel gives an address", public)

    adb("forward", "tcp:8765", "tcp:" + s["port"])
    local = "http://127.0.0.1:8765"
    # Discovery documents carry the public address, so the local flow only follows the paths.
    token = link(local)
    mcp = Client(local, token)
    names = [t["name"] for t in json.loads(mcp.raw("tools/list", {})[2])["result"]["tools"]]
    check(names == ["phone"], "a single tool", str(names))

    shot("home", "home")
    err, text, _ = mcp.call("get_screen")
    check(err and "blocked" in text, "cannot read Phone Use's own screen", text[:60])
    err, text, _ = mcp.call("open_app", app="Settings")
    check(not err, "open_app", text[:60])
    time.sleep(3)
    err, text, _ = mcp.call("get_screen")
    check(not err and "com.android.settings" in text, "get_screen reads Settings", text[:80].replace("\n", " "))
    open("out/screen.txt", "w").write(text)
    check(not mcp.call("swipe", x1=500, y1=800, x2=500, y2=300)[0], "swipe")
    err, text, _ = mcp.call("screenshot")
    check(err and "screenshots_not_allowed" in text, "screenshot refused without consent")
    send("--es screenshots yes")
    time.sleep(2)
    err, text, image = mcp.call("screenshot")
    if API >= 30:
        check(not err and bool(image), "screenshot after consent", text[:80])
    else:
        check(err and "unsupported" in text, "screenshot says it needs Android 11", text[:80])
    if image:
        open("out/screenshots/ai-view.jpg", "wb").write(base64.b64decode(image))
    check(not mcp.call("key", key="home")[0], "press_key home")
    check(not mcp.call("report", status="completed", summary="Opened Settings and scrolled")[0], "report_task_status")
    time.sleep(2)
    adb("shell", "cmd", "statusbar", "expand-notifications")
    shot("notification")
    adb("shell", "cmd", "statusbar", "collapse")
    check("Task finished" in adb("shell", "dumpsys", "notification", "--noredact"), "completion notification posted")
    approval(mcp)
    always_allow(mcp)
    full_control(mcp, apk)
    more_actions(mcp)
    new_features(mcp)
    finding(mcp)
    locking(mcp)
    mcp.call("device_info")
    time.sleep(66)  # The idle fallback waits 60 seconds by default.
    check("no more calls" in adb("logcat", "-d", "-s", "PhoneUse:I"), "idle fallback announces the end")
    shot("activity", "activity")
    shot("connect", "connect", 5)
    for screen in ("settings", "ai", "permissions", "finish", "password", "look", "updates"):
        shot(screen, screen)
    shot("help", "help")
    shot("adb", "adb")
    shot("rules", "rules")
    shot("guide-gemini", "guide:gemini")
    shot("guide-address", "guide:address")
    shot("guide-claude", "guide:claude")
    shot("guide-chatgpt", "guide:chatgpt")
    shot("status", "status")
    adb("shell", "wm", "size", "1600x2560")
    adb("shell", "wm", "density", "320")
    shot("tablet-status", "status", 6)
    check(any(t == "Activity" for t, _, _ in texts()), "the status screen draws at tablet size")
    adb("shell", "wm", "size", "reset")
    adb("shell", "wm", "density", "reset")
    time.sleep(3)

    if public != "null":
        ok = False
        for _ in range(30):
            try:
                if http(public + "/health")[0] == 200:
                    ok = True
                    break
            except Exception:
                pass
            time.sleep(4)
        check(ok, "public address answers /health through Cloudflare")
        if ok:
            remote = Client(public, link(public))
            err, text, _ = remote.call("device_info")
            check(not err, "tool call through the tunnel", text[:80].replace("\n", " "))
    for _ in range(20):
        if status().get("reached") == "true":
            break
        time.sleep(5)
    check(status().get("reached") == "true", "the app's own check reached its public address")
    send("--es session stop")
    time.sleep(3)
    check(status().get("running") == "false", "session stops")
    navigation()
    if API >= 34:
        picked_folder()
    looks()
    update_screens()
    # Only where the test can drive Android's own menus: on the Android 14 image Developer options does not open.
    if API >= 35:
        pairing()


try:
    main()
except Exception as e:
    check(False, "test script", repr(e))
finally:
    open("out/logcat.txt", "w").write("\n".join(adb("logcat", "-d", "-v", "brief", "PhoneUse:V", "PhoneUseTunnel:V", "AndroidRuntime:E", "*:S").splitlines()[-300:]))
sys.exit(1 if any(r.startswith("FAIL") for r in results) else 0)
