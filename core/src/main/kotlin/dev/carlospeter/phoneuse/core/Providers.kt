package dev.carlospeter.phoneuse.core

enum class ProviderKind(val label: String, val defaultUrl: String) {
    GEMINI("Google Gemini", "https://generativelanguage.googleapis.com/v1beta"),
    OPENAI("OpenAI", "https://api.openai.com/v1"),
    ANTHROPIC("Anthropic", "https://api.anthropic.com/v1"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1"),
    COMPATIBLE("OpenAI-compatible", "")
}

/** FAST is for simple requests, STRONG for long multi-step ones. Prices are optional, in USD per million tokens. */
enum class Tier { FAST, STRONG }

data class ModelConfig(
    val id: String,
    val tools: Boolean = true,
    val vision: Boolean = true,
    val tier: Tier = Tier.STRONG,
    val inputPrice: Double? = null,
    val outputPrice: Double? = null
) {
    fun toMap() = mapOf("id" to id, "tools" to tools, "vision" to vision, "tier" to tier.name, "in" to inputPrice, "out" to outputPrice)

    companion object {
        fun from(m: Map<String, Any?>) = ModelConfig(
            m.str("id"), m.bool("tools", true), m.bool("vision", true),
            Tier.entries.firstOrNull { it.name == m.str("tier") } ?: Tier.STRONG, m.num("in"), m.num("out")
        )
    }
}

/** A provider the user added. The API key is stored apart from this, encrypted. */
data class ProviderConfig(
    val id: String,
    val kind: ProviderKind,
    val name: String,
    val baseUrl: String = kind.defaultUrl,
    val enabled: Boolean = true,
    val models: List<ModelConfig> = emptyList(),
    /** Needs no account: the provider answers without a key. [anonKey] is the placeholder some of them expect. */
    val keyless: Boolean = false,
    val anonKey: String = "",
    /** How many API keys are stored for it. They are tried in turn, and the next one is used when one is refused or rate limited. */
    val keys: Int = 1,
    /** The provider may keep or look at what it is sent. Shown to the user and never used for private material. */
    val logsPrompts: Boolean = false,
    /** Requests per minute allowed for each model (0 = unknown), used to wait instead of failing. */
    val perModelRpm: Int = 0,
    /** "user", or "free" for providers from the built-in list or the online list. */
    val source: String = "user"
) {
    /** A server on this phone itself, such as a model run in Termux. Nothing sent to it leaves the phone. */
    val onDevice: Boolean get() = runCatching { java.net.URI(baseUrl).host in setOf("localhost", "127.0.0.1", "[::1]", "::1") }.getOrDefault(false)

    fun toMap() = mapOf(
        "id" to id, "kind" to kind.name, "name" to name, "url" to baseUrl, "enabled" to enabled, "models" to models.map { it.toMap() },
        "keyless" to keyless, "anonKey" to anonKey, "keys" to keys, "logs" to logsPrompts, "rpm" to perModelRpm, "source" to source
    )

    companion object {
        fun from(m: Map<String, Any?>): ProviderConfig {
            val kind = ProviderKind.entries.firstOrNull { it.name == m.str("kind") } ?: ProviderKind.COMPATIBLE
            return ProviderConfig(
                m.str("id"), kind, m.str("name"), m.str("url"), m.bool("enabled", true), m["models"].asList().map { ModelConfig.from(it.asMap()) },
                m.bool("keyless"), m.str("anonKey"), m.long("keys").toInt().coerceAtLeast(1), m.bool("logs"), m.long("rpm").toInt(), m.str("source").ifBlank { "user" }
            )
        }
    }
}

data class ModelRef(val providerId: String, val modelId: String)

/** One box in the model flow: try this model, with this key (or each key in turn when [key] is -1). */
data class FlowNode(val providerId: String, val modelId: String, val key: Int = -1, val enabled: Boolean = true) {
    fun toMap() = mapOf("provider" to providerId, "model" to modelId, "key" to key, "enabled" to enabled)

    companion object {
        fun from(m: Map<String, Any?>) = FlowNode(m.str("provider"), m.str("model"), m.num("key")?.toInt() ?: -1, m.bool("enabled", true))
    }
}

/** [providers] is in priority order: earlier ones are tried first. */
data class ModelPrefs(
    val providers: List<ProviderConfig> = emptyList(),
    val pinned: ModelRef? = null,
    val fallback: Boolean = true,
    /** 0 means no limit for steps and tokens. */
    val maxSteps: Int = 30,
    val maxTokensPerTask: Long = 400_000,
    /** 0 means no money limit. It only counts models that have prices entered. */
    val maxCostPerTask: Double = 0.0,
    /** The order models are tried in. Empty means "the providers as listed". */
    val flow: List<FlowNode> = emptyList(),
    /** Last in the chain: free models that need no key. Off until the user turns it on, because the providers can see what is sent. */
    val useFree: Boolean = false,
    /** The free providers, from the built-in list and the online list. */
    val free: List<ProviderConfig> = emptyList()
)

data class Need(val vision: Boolean, val tools: Boolean = true, val tier: Tier, /** False once private material was read or captured. */ val anonymousOk: Boolean = true)

data class Candidate(val provider: ProviderConfig, val model: ModelConfig, val keyIndex: Int = 0) {
    val ref get() = ModelRef(provider.id, model.id)
    val label get() = "${model.id} · ${provider.name}" + if (provider.keys > 1) " (key ${keyIndex + 1})" else ""
    /** Identifies this exact model and key for cool-down bookkeeping. */
    val slot get() = "${provider.id}|${model.id}|$keyIndex"
}

object ModelSelector {
    /** Long or multi-part requests go to a STRONG model. A simple guess the user can override by pinning a model. */
    fun tierFor(request: String): Tier {
        val words = request.trim().split(Regex("\\s+")).size
        val many = Regex("\\b(and|then|after|each|every|all|organi[sz]e|compare|find|check)\\b|[,;،]|\\sو", RegexOption.IGNORE_CASE)
        return if (words <= 8 && !many.containsMatchIn(request)) Tier.FAST else Tier.STRONG
    }

    /**
     * Every model able to do the job, best first. The pinned model leads when it can; the others follow only
     * if [ModelPrefs.fallback] is on. A model lacking a needed ability is never returned.
     */
    fun candidates(prefs: ModelPrefs, need: Need): List<Candidate> {
        fun fits(c: Candidate) = (!need.tools || c.model.tools) && (!need.vision || c.model.vision)
        fun keysOf(p: ProviderConfig, wanted: Int = -1): List<Int> =
            if (p.keyless) listOf(0) else if (wanted in 0 until p.keys) listOf(wanted) else (0 until p.keys.coerceAtLeast(1)).toList()
        val byId = prefs.providers.filter { it.enabled }.associateBy { it.id }
        val own: List<Candidate> = if (prefs.flow.isEmpty()) {
            // Stable sort: provider priority and the user's model order are kept within a tier.
            prefs.providers.filter { it.enabled }.flatMap { p -> p.models.flatMap { m -> keysOf(p).map { Candidate(p, m, it) } } }
                .filter(::fits).sortedBy { if (it.model.tier == need.tier) 0 else 1 }
        } else {
            prefs.flow.filter { it.enabled }.flatMap { node ->
                val p = byId[node.providerId] ?: return@flatMap emptyList()
                val m = p.models.firstOrNull { it.id == node.modelId } ?: return@flatMap emptyList()
                keysOf(p, node.key).map { Candidate(p, m, it) }
            }.filter(::fits).distinctBy { it.slot }
        }
        val free = if (!prefs.useFree || !need.anonymousOk) emptyList() else
            prefs.free.filter { it.enabled }.flatMap { p -> p.models.map { Candidate(p, it, 0) } }.filter(::fits)
                .sortedBy { if (it.model.tier == need.tier) 0 else 1 }
        val ordered = own + free
        val pinned = prefs.pinned?.let { ref -> ordered.filter { it.ref == ref } }.orEmpty()
        return when {
            prefs.pinned == null -> if (prefs.fallback) ordered else ordered.take(1)
            pinned.isEmpty() -> if (prefs.fallback) ordered else emptyList()
            else -> if (prefs.fallback) pinned + (ordered - pinned.toSet()) else pinned
        }
    }

    /** USD for one reply, or null when the model has no prices entered. */
    fun cost(model: ModelConfig, input: Long, output: Long): Double? {
        val i = model.inputPrice ?: return null
        val o = model.outputPrice ?: return null
        return (input * i + output * o) / 1_000_000.0
    }
}
