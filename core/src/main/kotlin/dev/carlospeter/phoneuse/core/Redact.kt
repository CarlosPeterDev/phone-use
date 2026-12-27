package dev.carlospeter.phoneuse.core

/** Removes things that look like secrets before text is logged or exported. A safety net, not a guarantee. */
object Redact {
    private val rules = listOf(
        Regex("(?i)\\b(bearer|basic)\\s+[A-Za-z0-9._~+/=-]{8,}") to "$1 [redacted]",
        Regex("(?i)\\b([A-Za-z0-9_-]*(?:password|passwd|secret|token|api[_-]?key|authorization|cookie)[A-Za-z0-9_-]*)(\"?\\s*[=:]\\s*\"?)(?!\\[redacted]|(?:Bearer|Basic) )[^\\s\"&,;]+") to "$1$2[redacted]",
        Regex("(?i)(--(?:password|passwd|secret|token|api-key)\\s+)\\S+") to "$1[redacted]",
        Regex("\\b(gh[pousr]_[A-Za-z0-9]{20,}|sk-[A-Za-z0-9_-]{20,}|AIza[0-9A-Za-z_-]{30,}|AKIA[0-9A-Z]{16})\\b") to "[redacted]",
        Regex("https://[a-z0-9-]+\\.trycloudflare\\.com") to "https://[redacted].trycloudflare.com"
    )

    fun text(value: String): String = rules.fold(value) { text, (pattern, with) -> pattern.replace(text, with) }
}
