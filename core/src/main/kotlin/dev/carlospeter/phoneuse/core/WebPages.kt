package dev.carlospeter.phoneuse.core

import java.net.URI

/** Rules for the fetch_url tool: public https pages only, returned as short plain text. */
object WebPages {
    const val MAX_CHARS = 6000

    fun check(url: String): String? {
        if (url.length > 400) return "That address is too long."
        val uri = runCatching { URI(url) }.getOrNull() ?: return "That is not a web address."
        if (uri.scheme != "https") return "Only https addresses can be fetched."
        if (uri.userInfo != null) return "Addresses with a name or password are not allowed."
        val host = (uri.host ?: return "That is not a web address.").lowercase()
        val numeric = host.all { it.isDigit() || it == '.' || it == ':' || it == '[' || it == ']' }
        if (!host.contains('.') || host.endsWith(".local") || host.endsWith(".internal") || host == "localhost" || numeric) {
            return "Only public web sites can be fetched, not this phone, the local network or a bare IP address."
        }
        return null
    }

    /** Tags, scripts and styles removed, whitespace collapsed, and cut to a size that does not burn tokens. */
    fun text(body: String): String {
        val plain = body
            .replace(Regex("(?is)<(script|style|noscript|svg|head)\\b.*?</\\1>"), " ")
            .replace(Regex("(?s)<!--.*?-->"), " ")
            .replace(Regex("(?s)<[^>]*>"), " ")
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
            .replace(Regex("\\s+"), " ").trim()
        return if (plain.length <= MAX_CHARS) plain.ifBlank { "(the page has no readable text)" }
        else plain.take(MAX_CHARS) + " … (${plain.length - MAX_CHARS} more characters cut)"
    }
}
