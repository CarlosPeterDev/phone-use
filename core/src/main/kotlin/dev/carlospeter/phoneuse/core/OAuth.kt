package dev.carlospeter.phoneuse.core

import java.net.URI
import java.net.URLEncoder

/** Where linked clients and token digests are kept between runs. */
interface Store {
    fun load(): String?
    fun save(text: String)
}

/**
 * The OAuth 2.1 authorization server a web AI client needs before it will call a custom connector:
 * discovery (RFC 9728, RFC 8414), dynamic registration (RFC 7591), and the code flow with PKCE S256. The
 * owner approves a link by typing the connection password set in the app. Only digests of tokens and
 * client secrets are stored.
 *
 * Behaviour that real cloud clients depend on: `form-action` allows the redirect back, `HEAD /authorize`
 * answers 200, `redirect_uri` may be left out of the token exchange, refresh tokens are not rotated, and a
 * repeated consent submit still works.
 */
class OAuth(
    private val store: Store,
    private val passwordHash: () -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = {}
) {
    private class Client(val id: String, val name: String, val secretHash: String, val redirects: List<String>, var used: Long)
    private class Grant(val client: String, var expires: Long)
    private class Pending(val client: String, val redirect: String, val challenge: String, val state: String, val csrf: String, val expires: Long)
    private class Code(val client: String, val redirect: String, val challenge: String, val expires: Long)

    private val clients = LinkedHashMap<String, Client>()
    private val access = HashMap<String, Grant>()
    private val refresh = HashMap<String, Grant>()
    private val pending = LinkedHashMap<String, Pending>()
    private val codes = HashMap<String, Code>()
    private val logins = RateLimit(12, 10 * 60_000, clock)
    private val registrations = RateLimit(40, 60 * 60_000, clock)

    init {
        runCatching { restore(store.load() ?: "{}") }
    }

    @Synchronized
    fun linkedClients(): List<String> = refresh.values.filter { it.expires > clock() }.mapNotNull { clients[it.client]?.name }.distinct()

    @Synchronized
    fun revokeAll() {
        clients.clear(); access.clear(); refresh.clear(); pending.clear(); codes.clear()
        persist()
    }

    @Synchronized
    fun validAccess(token: String): Boolean = access[Secrets.sha256(token)]?.let { it.expires > clock() } == true

    /** Answers the OAuth routes; null for any other path. */
    fun handle(r: Request, base: String): Response? = when {
        r.path.startsWith("/.well-known/oauth-protected-resource") -> Response.json(200, mapOf(
            "resource" to "$base/mcp", "authorization_servers" to listOf(base),
            "bearer_methods_supported" to listOf("header"), "scopes_supported" to listOf("mcp")
        ))
        r.path.startsWith("/.well-known/oauth-authorization-server") || r.path.startsWith("/.well-known/openid-configuration") ->
            Response.json(200, mapOf(
                "issuer" to base, "authorization_endpoint" to "$base/authorize", "token_endpoint" to "$base/token",
                "registration_endpoint" to "$base/register", "revocation_endpoint" to "$base/revoke",
                "scopes_supported" to listOf("mcp"), "response_types_supported" to listOf("code"),
                "response_modes_supported" to listOf("query"),
                "grant_types_supported" to listOf("authorization_code", "refresh_token"),
                "token_endpoint_auth_methods_supported" to listOf("none", "client_secret_post", "client_secret_basic"),
                "code_challenge_methods_supported" to listOf("S256"),
                // Every authorization response carries `iss`, which lets ChatGPT use its stable return address.
                "authorization_response_iss_parameter_supported" to true
            ))
        r.path == "/register" && r.method == "POST" -> register(r)
        r.path == "/authorize" && r.method == "HEAD" -> Response.html(200, "")
        r.path == "/authorize" && r.method == "GET" -> authorize(r)
        r.path == "/authorize" && r.method == "POST" -> consent(r, base)
        r.path == "/token" && r.method == "POST" -> token(r)
        r.path == "/revoke" && r.method == "POST" -> revoke(r)
        else -> null
    }

    private fun allowedRedirect(uri: String): Boolean = runCatching {
        val u = URI(uri)
        u.fragment == null && u.host != null &&
            (u.scheme == "https" || (u.scheme == "http" && (u.host == "127.0.0.1" || u.host == "localhost")))
    }.getOrDefault(false)

    @Synchronized
    private fun register(r: Request): Response {
        registrations.take()?.let { return tooMany(it) }
        val body = runCatching { Json.obj(r.text) }.getOrElse { return Response.error(400, "invalid_client_metadata", "Body must be JSON") }
        val redirects = body["redirect_uris"].asList().filterIsInstance<String>()
        if (redirects.isEmpty() || redirects.size > 10 || !redirects.all(::allowedRedirect)) {
            return Response.error(400, "invalid_redirect_uri", "redirect_uris must be https or loopback addresses")
        }
        val method = body.str("token_endpoint_auth_method").ifEmpty { "client_secret_basic" }
        if (method !in listOf("none", "client_secret_post", "client_secret_basic")) {
            return Response.error(400, "invalid_client_metadata", "Unsupported token_endpoint_auth_method")
        }
        val id = "mcp_" + Secrets.token(16)
        val secret = if (method == "none") "" else Secrets.token()
        val name = body.str("client_name").ifBlank { "AI client" }.take(80)
        // Unused registrations are dropped first, so strangers cannot fill the list.
        val linked = refresh.values.map { it.client }.toSet()
        while (clients.size >= 100) clients.remove(clients.values.filter { it.id !in linked }.minByOrNull { it.used }?.id ?: break)
        clients[id] = Client(id, name, if (secret.isEmpty()) "" else Secrets.sha256(secret), redirects, clock())
        persist()
        log("A client named \"$name\" registered")
        val out = linkedMapOf<String, Any?>(
            "client_id" to id, "client_name" to name, "redirect_uris" to redirects,
            "token_endpoint_auth_method" to method, "grant_types" to listOf("authorization_code", "refresh_token"),
            "response_types" to listOf("code"), "client_id_issued_at" to clock() / 1000
        )
        if (secret.isNotEmpty()) { out["client_secret"] = secret; out["client_secret_expires_at"] = 0 }
        return Response.json(201, out)
    }

    @Synchronized
    private fun authorize(r: Request): Response {
        val q = r.query
        val client = clients[q["client_id"]] ?: return page(400, "Unknown client", "Remove the connector in your AI app and add it again.")
        val redirect = q["redirect_uri"] ?: ""
        if (redirect !in client.redirects) return page(400, "Wrong return address", "The return address is not registered for this client.")
        val challenge = q["code_challenge"] ?: ""
        if (q["response_type"] != "code" || q["code_challenge_method"] != "S256" || challenge.length !in 43..128) {
            return page(400, "Unsupported request", "This server needs the authorization code flow with PKCE S256.")
        }
        if (passwordHash() == null) return page(400, "No password yet", "Set a connection password in Phone Use first.")
        val id = Secrets.token(16)
        val p = Pending(client.id, redirect, challenge, q["state"] ?: "", Secrets.token(16), clock() + 15 * 60_000)
        pending.values.removeAll { it.expires < clock() }
        while (pending.size >= 50) pending.remove(pending.keys.first())
        pending[id] = p
        return consentPage(200, id, p, client, null)
    }

    private fun consent(r: Request, base: String): Response {
        val f = form(r.text)
        val id = f["req"] ?: ""
        val (p, client) = synchronized(this) {
            val p = pending[id]?.takeIf { it.expires > clock() }
            p to p?.let { clients[it.client] }
        }
        if (p == null || client == null) return page(400, "This page expired", "Go back to your AI app and connect again.")
        if (!Secrets.same(f["csrf"] ?: "", p.csrf)) return page(403, "Request refused", "The form did not match. Connect again.")
        logins.take()?.let { return page(429, "Too many tries", "Wait $it seconds and try again.") }
        val hash = passwordHash() ?: return page(400, "No password yet", "Set a connection password in Phone Use first.")
        if (!Secrets.checkPassword(f["password"] ?: "", hash)) {
            log("A wrong connection password was entered")
            return consentPage(401, id, p, client, "Wrong password.")
        }
        val code = Secrets.token()
        synchronized(this) {
            codes.values.removeAll { it.expires < clock() }
            codes[Secrets.sha256(code)] = Code(p.client, p.redirect, p.challenge, clock() + 300_000)
        }
        log("\"${client.name}\" was approved with the password")
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val join = if ('?' in p.redirect) "&" else "?"
        val state = if (p.state.isEmpty()) "" else "&state=${enc(p.state)}"
        return Response(302, headers = mapOf("Location" to "${p.redirect}${join}code=${enc(code)}&iss=${enc(base)}$state"))
    }

    @Synchronized
    private fun token(r: Request): Response {
        val f = form(r.text)
        var id = f["client_id"] ?: ""
        var secret = f["client_secret"] ?: ""
        r.header("authorization")?.takeIf { it.startsWith("Basic ", true) }?.let { h ->
            val pair = runCatching { String(java.util.Base64.getDecoder().decode(h.substring(6).trim())) }.getOrDefault("")
            id = form("x=" + pair.substringBefore(':'))["x"] ?: ""
            secret = form("x=" + pair.substringAfter(':', ""))["x"] ?: ""
        }
        val client = clients[id] ?: return Response.error(401, "invalid_client", "Unknown client")
        if (client.secretHash.isNotEmpty() && !Secrets.same(Secrets.sha256(secret), client.secretHash)) {
            return Response.error(401, "invalid_client", "Wrong client secret")
        }
        client.used = clock()
        fun bad(why: String) = Response.error(400, "invalid_grant", why)
        return when (f["grant_type"]) {
            "authorization_code" -> {
                val code = codes.remove(Secrets.sha256(f["code"] ?: "")) ?: return bad("Unknown or used code")
                if (code.expires < clock() || code.client != id) return bad("Code expired or issued to another client")
                // Some cloud relays leave redirect_uri out here, so it is compared only when sent.
                if (f["redirect_uri"]?.let { it != code.redirect } == true) return bad("redirect_uri does not match")
                if (!Secrets.same(Secrets.challenge(f["code_verifier"] ?: ""), code.challenge)) return bad("PKCE check failed")
                val refreshToken = Secrets.token()
                refresh[Secrets.sha256(refreshToken)] = Grant(id, clock() + REFRESH_MS)
                issue(id, refreshToken)
            }
            "refresh_token" -> {
                val value = f["refresh_token"] ?: ""
                val grant = refresh[Secrets.sha256(value)]?.takeIf { it.client == id && it.expires > clock() }
                    ?: return bad("Unknown or expired refresh token")
                grant.expires = clock() + REFRESH_MS
                issue(id, value)
            }
            else -> Response.error(400, "unsupported_grant_type", "Use authorization_code or refresh_token")
        }
    }

    private fun issue(client: String, refreshToken: String): Response {
        val token = Secrets.token()
        access.values.removeAll { it.expires < clock() }
        access[Secrets.sha256(token)] = Grant(client, clock() + ACCESS_MS)
        persist()
        return Response.json(200, mapOf(
            "access_token" to token, "token_type" to "Bearer", "expires_in" to ACCESS_MS / 1000,
            "refresh_token" to refreshToken, "scope" to "mcp"
        ))
    }

    @Synchronized
    private fun revoke(r: Request): Response {
        val hash = Secrets.sha256(form(r.text)["token"] ?: "")
        access.remove(hash)
        refresh.remove(hash)?.let { gone -> access.values.removeAll { it.client == gone.client } }
        persist()
        return Response(200)
    }

    private fun tooMany(wait: Int) = Response.error(429, "too_many_requests", "Slow down", mapOf("Retry-After" to "$wait"))

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun shell(status: Int, body: String) = Response.html(status,
        "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\">" +
            "<title>Phone Use</title><style>body{background:#0b0d17;color:#e8e9f5;font:16px system-ui;display:flex;justify-content:center;padding:24px}" +
            "main{max-width:360px;width:100%}input,button{box-sizing:border-box;width:100%;padding:14px;margin-top:12px;border-radius:12px;border:1px solid #333;font:inherit}" +
            "input{background:#15182a;color:inherit}button{background:#6c7bff;color:#fff;border:0}code{word-break:break-all;color:#9fe0c0}.e{color:#ff8a8a}" +
            ".pw{position:relative}.pw input{padding-right:58px}#eye{position:absolute;right:4px;top:15px;margin-top:0;width:48px;padding:10px;background:none;border:0;color:#a5a9c6}" +
            "#eye[aria-pressed=true]{color:#8c9bff}</style>" +
            "</head><body><main>$body</main></body></html>",
        mapOf(
            "Content-Security-Policy" to "default-src 'none'; script-src 'sha256-$SCRIPT_HASH'; style-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'; form-action https: http://127.0.0.1:* http://localhost:*",
            "X-Frame-Options" to "DENY", "Referrer-Policy" to "no-referrer"
        ))

    private fun page(status: Int, title: String, text: String) = shell(status, "<h2>${escape(title)}</h2><p>${escape(text)}</p>")

    private fun consentPage(status: Int, id: String, p: Pending, c: Client, error: String?) = shell(status,
        "<h2>Allow control of your phone?</h2><p><b>${escape(c.name)}</b> wants to use Phone Use. It will be able to see the screen and act on it.</p>" +
            "<p>It returns to <code>${escape(runCatching { URI(p.redirect).host }.getOrDefault(p.redirect))}</code>. Continue only if you started this.</p>" +
            (error?.let { "<p class=e>${escape(it)}</p>" } ?: "") +
            "<form method=post action=/authorize><input type=hidden name=req value=\"${escape(id)}\"><input type=hidden name=csrf value=\"${escape(p.csrf)}\">" +
            "<div class=pw><input type=password name=password id=pw placeholder=\"Connection password\" autofocus required>" +
            "<button type=button id=eye aria-label=\"Show password\" aria-pressed=false>$EYE</button></div>" +
            "<button>Allow</button></form><script>$SCRIPT</script>")

    private fun persist() {
        val now = clock()
        fun grants(m: Map<String, Grant>) = m.filterValues { it.expires > now }.map { (hash, g) -> listOf(hash, g.client, g.expires) }
        store.save(Json.write(mapOf(
            "clients" to clients.values.map { listOf(it.id, it.name, it.secretHash, it.redirects, it.used) },
            "access" to grants(access), "refresh" to grants(refresh)
        )))
    }

    private fun restore(text: String) {
        val data = Json.parse(text).asMap()
        for (row in data["clients"].asList().map { it.asList() }) {
            clients[row[0] as String] = Client(row[0] as String, row[1] as String, row[2] as String,
                row[3].asList().filterIsInstance<String>(), (row[4] as Number).toLong())
        }
        fun grants(key: String, into: HashMap<String, Grant>) {
            for (row in data[key].asList().map { it.asList() }) into[row[0] as String] = Grant(row[1] as String, (row[2] as Number).toLong())
        }
        grants("access", access)
        grants("refresh", refresh)
    }

    private companion object {
        const val SCRIPT = "var e=document.getElementById('eye'),p=document.getElementById('pw');" +
            "e.onclick=function(){var s=p.type==='password';p.type=s?'text':'password';e.setAttribute('aria-pressed',s);p.focus()}"
        val SCRIPT_HASH: String = java.util.Base64.getEncoder().encodeToString(
            java.security.MessageDigest.getInstance("SHA-256").digest(SCRIPT.toByteArray())
        )
        const val EYE = "<svg width=24 height=24 viewBox='0 0 24 24' fill=none stroke=currentColor stroke-width=2>" +
            "<path d='M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z'/><circle cx=12 cy=12 r=3 /></svg>"
        const val ACCESS_MS = 3600_000L
        const val REFRESH_MS = 30L * 24 * 3600_000
    }
}
