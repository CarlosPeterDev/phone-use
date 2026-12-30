import dev.carlospeter.phoneuse.core.*
import java.net.Socket
import kotlin.system.exitProcess

/** End-to-end checks of the server over a real socket: OAuth linking, MCP, limits and task completion. */
private var checks = 0
private fun check(ok: Boolean, what: String) {
    if (!ok) { println("FAIL: $what"); exitProcess(1) }
    checks++
}

private class Reply(val status: Int, val headers: Map<String, String>, val body: String) {
    val json get() = Json.obj(body)
}

private fun send(port: Int, method: String, path: String, headers: Map<String, String> = emptyMap(), body: String = ""): Reply =
    Socket("127.0.0.1", port).use { s ->
        val bytes = body.toByteArray()
        val head = "$method $path HTTP/1.1\r\nHost: test\r\nConnection: close\r\nContent-Length: ${bytes.size}\r\n" +
            headers.entries.joinToString("") { "${it.key}: ${it.value}\r\n" } + "\r\n"
        s.getOutputStream().write(head.toByteArray() + bytes)
        val text = String(s.getInputStream().readBytes())
        val top = text.substringBefore("\r\n\r\n").split("\r\n")
        Reply(top[0].split(' ')[1].toInt(), top.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() },
            text.substringAfter("\r\n\r\n"))
    }

private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

@Suppress("UNCHECKED_CAST")
fun main() {
    features(::check)
    links(::check)
    engine(::check)
    safety(::check)
    var saved: String? = null
    val store = object : Store {
        override fun load() = saved
        override fun save(text: String) { saved = text }
    }
    val password = Secrets.hashPassword("correct horse", 1000)
    val oauth = OAuth(store, { password })
    val announced = mutableListOf<Task>()
    val tracker = TaskTracker({ 1 }, { announced += it })
    val tools = listOf(
        Tool("echo", "Echo", listOf(Param("text", Type.STRING, "t", required = true))) { Output(it.string("text")) },
        Tool("boom", "Fails") { throw ToolException("accessibility_off", "Turn it on") },
        Tool("slow", "Slow", timeoutSeconds = 1) { Thread.sleep(5000); Output("no") },
        Tool("hidden", "Unavailable", available = { false }) { Output("no") }
    )
    val static = "static-token"
    val mcp = Mcp(tools, oauth, tracker, { Secrets.sha256(static) }, { "https://x.trycloudflare.com" }, "2.1.0", localToken = { "local-token" })
    val server = HttpServer(mcp::handle)
    val port = server.start(listOf(0))
    val redirect = "https://oauth-redirect.googleusercontent.com/r/x"

    check(send(port, "GET", "/health").status == 200, "health")
    val refused = send(port, "POST", "/mcp", body = "{}")
    check(refused.status == 401 && refused.headers["www-authenticate"]!!.contains("https://x.trycloudflare.com/.well-known/oauth-protected-resource"), "401 challenge")
    check(send(port, "GET", "/.well-known/oauth-protected-resource").json["resource"] == "https://x.trycloudflare.com/mcp", "resource metadata")
    val metadata = send(port, "GET", "/.well-known/oauth-authorization-server").body
    check(metadata.contains("S256") && metadata.contains("authorization_response_iss_parameter_supported"), "server metadata")
    for (callback in listOf("https://claude.ai/api/mcp/auth_callback", "https://chatgpt.com/connector_platform_oauth_redirect", "https://chatgpt.com/connector/oauth/abc123")) {
        check(send(port, "POST", "/register", body = """{"redirect_uris":["$callback"],"token_endpoint_auth_method":"none"}""").status == 201, "register $callback")
    }
    check(send(port, "HEAD", "/authorize").status == 200, "HEAD authorize")
    check(send(port, "POST", "/register", body = """{"redirect_uris":["http://evil.example/x"]}""").status == 400, "plain http redirect refused")

    val reg = send(port, "POST", "/register", body = """{"client_name":"Google","token_endpoint_auth_method":"client_secret_post","redirect_uris":["$redirect"]}""")
    check(reg.status == 201, "register")
    val id = reg.json["client_id"] as String
    val secret = reg.json["client_secret"] as String
    val verifier = Secrets.token(48)
    val consent = send(port, "GET", "/authorize?response_type=code&client_id=$id&redirect_uri=${enc(redirect)}&code_challenge=${Secrets.challenge(verifier)}&code_challenge_method=S256&state=abc")
    check(consent.status == 200 && consent.headers["content-security-policy"]!!.contains("form-action https:"), "consent page")
    val script = consent.body.substringAfter("<script>").substringBefore("</script>")
    val hash = java.util.Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(script.toByteArray()))
    check(consent.headers["content-security-policy"]!!.contains("script-src 'sha256-$hash'") && consent.body.contains("id=eye"), "show-password button")
    System.getenv("CONSENT_OUT")?.let { java.io.File(it).writeText(consent.body) }
    val req = Regex("name=req value=\"([^\"]+)\"").find(consent.body)!!.groupValues[1]
    val csrf = Regex("name=csrf value=\"([^\"]+)\"").find(consent.body)!!.groupValues[1]
    check(send(port, "POST", "/authorize", body = "req=$req&csrf=$csrf&password=wrong").status == 401, "wrong password")
    check(send(port, "POST", "/authorize", body = "req=$req&csrf=nope&password=correct+horse").status == 403, "wrong csrf")
    val allowed = send(port, "POST", "/authorize", body = "req=$req&csrf=$csrf&password=correct+horse")
    check(allowed.status == 302 && allowed.headers["location"]!!.startsWith("$redirect?code="), "redirect with code")
    check(send(port, "POST", "/authorize", body = "req=$req&csrf=$csrf&password=correct+horse").status == 302, "a resubmit still works")
    check(allowed.headers["location"]!!.contains("state=abc"), "state kept")
    val code = allowed.headers["location"]!!.substringAfter("code=").substringBefore('&')
    val exchange = "grant_type=authorization_code&code=$code&client_id=$id&client_secret=$secret"
    check(send(port, "POST", "/token", body = "$exchange&code_verifier=wrong").status == 400, "bad verifier")
    check(send(port, "POST", "/token", body = "$exchange&code_verifier=$verifier").status == 400, "a code works once")
    val again = send(port, "POST", "/authorize", body = "req=$req&csrf=$csrf&password=correct+horse").headers["location"]!!
    val token = send(port, "POST", "/token", body = "grant_type=authorization_code&code=${again.substringAfter("code=").substringBefore('&')}&client_id=$id&client_secret=$secret&code_verifier=$verifier")
    check(token.status == 200, "token without redirect_uri")
    val access = token.json["access_token"] as String
    val refresh = token.json["refresh_token"] as String
    val renewed = send(port, "POST", "/token", body = "grant_type=refresh_token&refresh_token=$refresh&client_id=$id&client_secret=$secret")
    check(renewed.json["refresh_token"] == refresh, "refresh token kept")
    check(!saved!!.contains(access) && !saved!!.contains(refresh) && !saved!!.contains(secret), "only digests stored")
    check(OAuth(store, { password }).validAccess(access), "tokens survive a restart")

    fun rpc(method: String, params: String = "{}", auth: String = access, extra: Map<String, String> = emptyMap(), rpcId: String = "1") =
        send(port, "POST", "/mcp", mapOf("Authorization" to "Bearer $auth") + extra, """{"jsonrpc":"2.0",${if (rpcId.isEmpty()) "" else "\"id\":$rpcId,"}"method":"$method","params":$params}""")

    val init = rpc("initialize", """{"protocolVersion":"2025-11-25","clientInfo":{"name":"test"}}""")
    val result = init.json["result"] as Map<String, Any?>
    check(result["protocolVersion"] == "2025-11-25" && (result["instructions"] as String).contains("action report"), "initialize")
    val session = mapOf("Mcp-Session-Id" to init.headers["mcp-session-id"]!!)
    check(rpc("notifications/initialized", extra = session, rpcId = "").status == 202, "notification")
    val list = rpc("tools/list", extra = session).body
    val listed = (rpc("tools/list").json["result"] as Map<String, Any?>)["tools"] as List<Map<String, Any?>>
    check(listed.size == 1 && listed[0]["name"] == "phone" && (listed[0]["annotations"] as Map<String, Any?>)["readOnlyHint"] == false, "one tool")
    check(list.contains("report") && list.contains("echo") && !list.contains("hidden"), "actions listed")
    check(rpc("tools/list", auth = "local-token").status == 200, "local token")
    check(send(port, "GET", "/favicon.ico").headers["content-type"] == "image/png", "icon served")
    check(send(port, "GET", "/mcp", mapOf("Authorization" to "Bearer $access")).status == 405, "GET is 405")
    check(rpc("tools/list", auth = "nope").status == 401, "bad token")
    check(rpc("tools/list", auth = static).status == 200, "static token")
    check(rpc("tools/list", extra = mapOf("Origin" to "https://evil.example")).status == 403, "origin")
    check(rpc("tools/list", extra = mapOf("Mcp-Session-Id" to "gone")).status == 404, "unknown session")

    check(rpc("tools/call", """{"name":"phone","arguments":{"action":"echo","text":"hi"}}""", extra = session).body.contains("\"text\":\"hi\""), "call")
    check(rpc("tools/call", """{"name":"phone","arguments":{"action":"echo"}}""").body.contains("bad_arguments"), "missing argument")
    check(rpc("tools/call", """{"name":"phone","arguments":{"action":"boom"}}""").body.contains("accessibility_off"), "typed error")
    check(rpc("tools/call", """{"name":"phone","arguments":{"action":"slow"}}""").body.contains("timeout"), "tool timeout")
    check(rpc("tools/call", """{"name":"phone","arguments":{"action":"hidden"}}""").body.contains("not_available"), "switched-off action")
    check(announced.isEmpty(), "not finished yet")
    check(rpc("tools/call", """{"name":"phone","arguments":{"action":"report","status":"completed","summary":"done"}}""").status == 200, "report")
    check(announced.size == 1 && announced[0].status == "completed" && announced[0].calls.size == 3, "announced once: ${announced.size}")
    Thread.sleep(1500)
    check(announced.size == 1, "no idle announcement after a report")

    rpc("tools/call", """{"name":"phone","arguments":{"action":"echo","text":"x"}}""")
    Thread.sleep(1800)
    check(announced.size == 2 && announced[1].status == "finished" && !announced[1].reported, "idle fallback")
    tracker.report("completed", "late")
    check(announced.size == 3 && announced[2].reported && tracker.history().last().status == "completed", "a late report is still announced")
    check(TaskTracker.decode(TaskTracker.encode(tracker.history())) == tracker.history(), "log round trip")

    var limited = false
    repeat(320) { if (rpc("tools/call", """{"name":"phone","arguments":{"action":"echo","text":"x"}}""").status == 429) limited = true }
    check(limited, "rate limit")

    oauth.revokeAll()
    check(rpc("tools/list").status == 401, "revoked")
    check(Sensitive.needsConfirmation("Send") && Sensitive.needsConfirmation("إرسال") && !Sensitive.needsConfirmation("Sender name"), "sensitive labels")
    check(Updates.parse("""{"tag_name":"v2.1.0","assets":[{"name":"a.apk","browser_download_url":"https://github.com/o/r/releases/download/v2.1.0/a.apk"}]}""", "o/r", "2.0.0") != null, "update found")
    fun release(tag: String, body: String) = """{"tag_name":"$tag","body":"$body","assets":[{"name":"a.apk","browser_download_url":"https://github.com/o/r/releases/download/$tag/a.apk"}]}"""
    val two = Updates.parseList("[" + release("v2.1.0", "Fixed:\\n- one") + "," + release("v2.2.0", "What's new:\\n- two") + "]", "o/r", "2.0.0")
    check(two?.tag == "v2.2.0" && two.notes == "What's new:\n- two", "the description is kept exactly")
    check(two?.skipped == listOf(ReleaseNotes("v2.1.0", "Fixed:\n- one")), "skipped releases keep their own notes")
    check(Updates.parse("""{"tag_name":"v2.1.0","prerelease":true,"assets":[]}""", "o/r", "2.0.0") == null, "prerelease ignored")
    check(!Updates.mayInstall("a", "a", setOf("11"), setOf("22")), "other signer refused")

    server.stop()
    lockChecks(store, password)
    println("All $checks checks passed")
    exitProcess(0)
}

@Suppress("UNCHECKED_CAST")
private fun lockChecks(store: Store, password: String) {
    var locked = false
    var now = 0L
    var asked = false
    val gate = LockGate({ locked }, { asked = it }, { System.currentTimeMillis() + now }, pollMs = 20)
    val ran = mutableListOf<String>()
    var inFront = "one.app"
    fun act(name: String) = Tool(name, name, listOf(Param("text", Type.STRING, "t"))) { ran += "$name ${it.string("text")}".trim(); Output("ok") }
        .also { it.needsUnlock = true }
    val tracker = TaskTracker({ 1 }, {}, holding = { gate.pending().isNotEmpty() })
    val mcp = Mcp(listOf(act("tap"), act("type")), OAuth(store, { password }), tracker, { null }, { null }, "t",
        localToken = { "t" }, gate = gate, front = { inFront })
    fun rpc(method: String, params: String, id: Boolean = true) = mcp.handle(
        Request("POST", "/mcp", emptyMap(), mapOf("authorization" to "Bearer t"),
            """{"jsonrpc":"2.0",${if (id) "\"id\":1," else ""}"method":"$method","params":$params}""".toByteArray())
    ).body.toString(Charsets.UTF_8)
    fun phone(args: String) = rpc("tools/call", """{"name":"phone","arguments":$args}""")

    check(phone("""{"action":"tap"}""").contains("ok") && ran == listOf("tap"), "runs while unlocked")
    locked = true
    ran.clear()
    check(phone("""{"action":"tap"}""").contains("device_locked") && ran.isEmpty(), "lock detected")
    check(asked && gate.pending().size == 1, "owner asked and work held")
    check(phone("""{"action":"get_task_status"}""").contains("Held until unlock: tap"), "status shows held work")
    check(gate.take().isEmpty() && gate.pending().size == 1, "nothing is handed out while locked")
    check(phone("""{"action":"wait_for_unlock","timeout":1}""").contains("timeout") && gate.pending().size == 1, "timeout keeps the work")
    Thread.sleep(1500)
    check(tracker.history().last().status == null, "a held task is not announced as finished")

    var reply = ""
    var waiting = Thread { reply = phone("""{"action":"wait_for_unlock","timeout":10}""") }.apply { start() }
    Thread.sleep(200)
    check(ran.isEmpty(), "nothing runs before the unlock")
    locked = false
    waiting.join(5000)
    check(reply.contains("Resumed") && ran == listOf("tap") && gate.pending().isEmpty() && !asked, "resumed once after unlock")

    locked = true
    ran.clear()
    phone("""{"action":"type","text":"a"}""")
    waiting = Thread { reply = phone("""{"action":"wait_for_unlock","timeout":10}""") }.apply { start() }
    Thread.sleep(200)
    rpc("notifications/cancelled", "{}", id = false)
    waiting.join(5000)
    check(reply.contains("cancelled") && gate.pending().isEmpty(), "cancellation")
    locked = false
    check(ran.isEmpty(), "cancelled work never runs")

    locked = true
    val sequence = """{"action":"run_sequence","steps":[{"action":"tap"},{"action":"type","text":"b"}]}"""
    check(phone(sequence).contains("held") && gate.pending().size == 2, "a sequence is held")
    locked = false
    check(phone("""{"action":"wait_for_unlock"}""").contains("Step 2 type") && ran == listOf("tap", "type b"), "a sequence resumes in order")

    locked = true
    phone("""{"action":"tap"}""")
    now += LockGate.KEEP_MS + 1
    check(gate.pending().isEmpty(), "stale work is dropped")
    locked = false
    ran.clear()
    check(phone("""{"action":"run_sequence","steps":[{"action":"tap"},{"action":"nope"}]}""").contains("Step 2") && ran.isEmpty(), "steps are checked first")
    check(phone("""{"action":"run_sequence","steps":[{"action":"run_sequence","steps":[]}]}""").contains("cannot be part"), "no nesting")
    ran.clear()
    val began = System.currentTimeMillis()
    phone("""{"action":"run_sequence","steps":[{"action":"tap","delay_ms":600},{"action":"tap"}]}""")
    check(ran.size == 2 && System.currentTimeMillis() - began >= 600, "each step's delay is waited")
    ran.clear()
    check(phone("""{"action":"run_sequence","steps":[{"action":"tap","delay_ms":60000},{"action":"tap"}]}""").contains("delay_ms") && ran.isEmpty(),
        "a long delay is refused before anything runs")
    val changer = Thread { Thread.sleep(250); inFront = "other.app" }.apply { start() }
    check(phone("""{"action":"run_sequence","steps":[{"action":"tap","delay_ms":700},{"action":"tap"}]}""").contains("screen_changed") && ran.size == 1,
        "a sequence stops when another app comes to the front")
    changer.join()
    check(rpc("tools/list", "{}").contains("delay_ms"), "the step delay is discoverable")
    val schema = (Json.obj(rpc("tools/list", "{}"))["result"] as Map<String, Any?>).toString()
    check(schema.contains("steps") && schema.contains("wait_for_unlock") && schema.contains("items"), "new actions are discoverable")
    check(phone("""{"action":"help"}""").contains("run_sequence") && phone("""{"action":"help","topic":"report"}""").contains("summary"), "help lists and explains")
    check(phone("""{"action":"click"}""").contains("Unknown action: click") && phone("{}").contains("How to work"), "not understood returns the help")
    check(phone("""{"action":"report"}""").contains("bad_arguments") && phone("""{"action":"report"}""").contains("summary"), "bad arguments explain the action")
}
