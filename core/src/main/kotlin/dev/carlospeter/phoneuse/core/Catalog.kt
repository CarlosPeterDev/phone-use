package dev.carlospeter.phoneuse.core

import java.net.URI

/** Checks for addresses typed by the user or read from an online list. */
object Urls {
    private val local = setOf("localhost", "127.0.0.1", "[::1]", "::1")

    /** Why [url] cannot be a provider's base address, or null when it can. Only https is accepted; http only for this phone itself. */
    fun checkBase(url: String): String? {
        val text = url.trim()
        if (text.length > 300 || text.any { it.isWhitespace() }) return "That is not a web address."
        val uri = runCatching { URI(text) }.getOrNull() ?: return "That is not a web address."
        val host = uri.host ?: return "That is not a web address."
        if (uri.userInfo != null) return "The address must not contain a name or password."
        if (uri.query != null || uri.fragment != null) return "Leave out everything after a ? or #."
        return when {
            uri.scheme == "https" -> null
            uri.scheme == "http" && host in local -> null
            uri.scheme == "http" -> "Use https://. Plain http is only allowed for a server on this phone (localhost)."
            else -> "The address must start with https://"
        }
    }
}

/** A provider the user can add from a list, with everything needed to do it right. */
data class ReadyProvider(
    val id: String,
    val name: String,
    val kind: ProviderKind,
    val baseUrl: String,
    /** Where to get a key, shown as text, never opened silently. */
    val keyPage: String,
    val note: String,
    val freeTier: Boolean = false,
    val local: Boolean = false
)

object Catalog {
    val ready = listOf(
        ReadyProvider("gemini", "Google Gemini", ProviderKind.GEMINI, ProviderKind.GEMINI.defaultUrl, "aistudio.google.com/apikey", "Free tier with limits. Sees images.", freeTier = true),
        ReadyProvider("openrouter", "OpenRouter", ProviderKind.OPENROUTER, ProviderKind.OPENROUTER.defaultUrl, "openrouter.ai/keys", "Hundreds of models; those ending in :free cost nothing.", freeTier = true),
        ReadyProvider("groq", "Groq", ProviderKind.COMPATIBLE, "https://api.groq.com/openai/v1", "console.groq.com/keys", "Very fast. Free tier with limits.", freeTier = true),
        ReadyProvider("cerebras", "Cerebras", ProviderKind.COMPATIBLE, "https://api.cerebras.ai/v1", "cloud.cerebras.ai", "Very fast. Free tier with limits.", freeTier = true),
        ReadyProvider("mistral", "Mistral", ProviderKind.COMPATIBLE, "https://api.mistral.ai/v1", "console.mistral.ai/api-keys", "Free experiment tier with limits.", freeTier = true),
        ReadyProvider("github", "GitHub Models", ProviderKind.COMPATIBLE, "https://models.github.ai/inference", "github.com/settings/tokens", "Free with a GitHub token that has the models permission.", freeTier = true),
        ReadyProvider("nvidia", "NVIDIA NIM", ProviderKind.COMPATIBLE, "https://integrate.api.nvidia.com/v1", "build.nvidia.com", "Free credits for developers.", freeTier = true),
        ReadyProvider("sambanova", "SambaNova", ProviderKind.COMPATIBLE, "https://api.sambanova.ai/v1", "cloud.sambanova.ai", "Fast. Free tier with limits.", freeTier = true),
        ReadyProvider("huggingface", "Hugging Face", ProviderKind.COMPATIBLE, "https://router.huggingface.co/v1", "huggingface.co/settings/tokens", "Many open models through one key.", freeTier = true),
        ReadyProvider("openai", "OpenAI", ProviderKind.OPENAI, ProviderKind.OPENAI.defaultUrl, "platform.openai.com/api-keys", "Paid."),
        ReadyProvider("anthropic", "Anthropic Claude", ProviderKind.ANTHROPIC, ProviderKind.ANTHROPIC.defaultUrl, "console.anthropic.com/settings/keys", "Paid."),
        ReadyProvider("deepseek", "DeepSeek", ProviderKind.COMPATIBLE, "https://api.deepseek.com/v1", "platform.deepseek.com/api_keys", "Low price. Text only."),
        ReadyProvider("xai", "xAI Grok", ProviderKind.COMPATIBLE, "https://api.x.ai/v1", "console.x.ai", "Paid."),
        ReadyProvider("together", "Together AI", ProviderKind.COMPATIBLE, "https://api.together.xyz/v1", "api.together.ai/settings/api-keys", "Many open models. Paid."),
        ReadyProvider("fireworks", "Fireworks AI", ProviderKind.COMPATIBLE, "https://api.fireworks.ai/inference/v1", "fireworks.ai/account/api-keys", "Many open models. Paid."),
        ReadyProvider("ollama", "Ollama on this phone", ProviderKind.COMPATIBLE, "http://localhost:11434/v1", "", "A model you run yourself, for example in Termux. Nothing leaves the phone.", local = true),
        ReadyProvider("lmstudio", "LM Studio on this phone", ProviderKind.COMPATIBLE, "http://localhost:1234/v1", "", "A local server. Nothing leaves the phone.", local = true)
    )

    fun find(id: String) = ready.firstOrNull { it.id == id }

    fun provider(r: ReadyProvider, newId: String): ProviderConfig =
        ProviderConfig(newId, r.kind, r.name, r.baseUrl, keyless = r.local, keys = if (r.local) 0 else 1)
}

/**
 * Free models that need no account or key. The built-in list is only a starting point: the online list
 * ([FreeList]) replaces it whenever it can be fetched, so addresses can be fixed without a new app version.
 * Nothing here is promised to work; the app checks each one and says so.
 */
object FreeModels {
    private fun m(id: String, tools: Boolean = true, vision: Boolean = false, fast: Boolean = false) =
        ModelConfig(id, tools, vision, if (fast) Tier.FAST else Tier.STRONG)

    val builtIn: List<ProviderConfig> = listOf(
        ProviderConfig(
            "free-ovh", ProviderKind.COMPATIBLE, "OVHcloud (no key)", "https://oai.endpoints.kepler.ai.cloud.ovh.net/v1", true,
            listOf(
                m("gpt-oss-120b"), m("qwen-3-5-397b", vision = true), m("qwen-3-8-27b", vision = true), m("qwen3-vl-30b-a3b", vision = true),
                m("qwen3-6-35b-a3b"), m("gemma-4-26b-a4b"), m("mistral-small-3-2-24b-instruct-2506", vision = true), m("nemotron3-nano-30b"),
                m("nemotron3-omni-30b", vision = true), m("gpt-oss-20b", fast = true), m("qwen-3-5-9b", vision = true, fast = true),
                m("deepseek-v4-1-flash-1017", vision = true), m("laguna-xs-2-1"), m("olala-v1-0-mini-7a1b", fast = true)
            ),
            keyless = true, keys = 0, logsPrompts = false, perModelRpm = 2, source = "free"
        ),
        ProviderConfig(
            "free-kilo", ProviderKind.COMPATIBLE, "Kilo Gateway (no key)", "https://api.kilo.ai/api/gateway", true,
            listOf(
                m("nvidia/nemotron-3-ultra-550b-a55b:free"), m("nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free"), m("nvidia/nemotron-3.5-super-vl:free", vision = true),
                m("nvidia/nemotron-3.5-lightning:free", fast = true), m("kilo-auto/free"), m("openrouter/free")
            ),
            keyless = true, keys = 0, logsPrompts = true, perModelRpm = 0, source = "free"
        ),
        ProviderConfig(
            "free-horde", ProviderKind.COMPATIBLE, "AI Horde (volunteers, slow)", "https://oai.aihorde.net/v1", false,
            emptyList(), keyless = true, anonKey = "0000000000", keys = 0, logsPrompts = true, source = "free"
        )
    )

    /** Everything counted by the online list that is not built in, merged by id: the online copy wins. */
    fun merge(base: List<ProviderConfig>, online: List<ProviderConfig>): List<ProviderConfig> {
        val ids = online.map { it.id }.toSet()
        return online + base.filter { it.id !in ids }
    }
}

/** The online list of free models, a JSON file kept in a GitHub gist. Every field is checked before use. */
object FreeList {
    const val MAX_PROVIDERS = 40
    const val MAX_MODELS = 80

    class Result(val providers: List<ProviderConfig>, val local: List<LocalModel>, val updated: String, val skipped: List<String>)

    /** Copy-paste often leaves invisible characters (byte-order mark, zero-width or non-breaking spaces) around the text. */
    fun clean(text: String): String = text.trim { it.isWhitespace() || it == '\u00A0' || Character.getType(it) == Character.FORMAT.toInt() || Character.isISOControl(it) }

    fun parse(json: String): Result {
        val root = Json.obj(clean(json))
        val skipped = mutableListOf<String>()
        val providers = root["providers"].asList().map { it.asMap() }.take(MAX_PROVIDERS).mapNotNull { p ->
            val id = p.str("id").filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(40)
            val url = p.str("baseUrl").trim()
            val problem = when {
                id.isBlank() -> "missing id"
                Urls.checkBase(url) != null -> Urls.checkBase(url)
                else -> null
            }
            if (problem != null) { skipped += "${p.str("name").ifBlank { id }}: $problem"; return@mapNotNull null }
            val models = p["models"].asList().map { it.asMap() }.take(MAX_MODELS).mapNotNull { m ->
                val mid = m.str("id").trim().takeIf { it.isNotBlank() && it.length <= 120 && it.none { c -> c.isWhitespace() || c.isISOControl() } } ?: return@mapNotNull null
                ModelConfig(mid, m.bool("tools", true), m.bool("vision", false), if (m.bool("fast")) Tier.FAST else Tier.STRONG)
            }
            // A list can only name a placeholder key such as "unused"; it can never supply a real credential.
            val anon = p.str("key").trim().takeIf { it.length <= 24 && it.all { c -> c.isLetterOrDigit() || c in "-_" } } ?: ""
            ProviderConfig(
                "free-$id", ProviderKind.COMPATIBLE, p.str("name").take(60).ifBlank { id }, url.trimEnd('/'), p.bool("enabled", true), models,
                keyless = true, anonKey = anon, keys = 0, logsPrompts = p.bool("logsPrompts", true), perModelRpm = p.long("perModelRpm").toInt().coerceIn(0, 600), source = "free"
            )
        }
        val local = root["local"].asList().map { it.asMap() }.take(20).mapNotNull { LocalModel.fromList(it) }
        return Result(providers, local, root.str("updated").take(40), skipped)
    }
}
