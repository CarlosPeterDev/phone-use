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
    val models: List<ModelConfig> = emptyList()
) {
    /** A server on this phone itself, such as a model run in Termux. Nothing sent to it leaves the phone. */
    val onDevice: Boolean get() = runCatching { java.net.URI(baseUrl).host in setOf("localhost", "127.0.0.1", "[::1]", "::1") }.getOrDefault(false)

    fun toMap() = mapOf("id" to id, "kind" to kind.name, "name" to name, "url" to baseUrl, "enabled" to enabled, "models" to models.map { it.toMap() })

    companion object {
        fun from(m: Map<String, Any?>): ProviderConfig {
            val kind = ProviderKind.entries.firstOrNull { it.name == m.str("kind") } ?: ProviderKind.COMPATIBLE
            return ProviderConfig(m.str("id"), kind, m.str("name"), m.str("url"), m.bool("enabled", true), m["models"].asList().map { ModelConfig.from(it.asMap()) })
        }
    }
}

data class ModelRef(val providerId: String, val modelId: String)

/** [providers] is in priority order: earlier ones are tried first. */
data class ModelPrefs(
    val providers: List<ProviderConfig> = emptyList(),
    val pinned: ModelRef? = null,
    val fallback: Boolean = true,
    val maxSteps: Int = 30,
    val maxTokensPerTask: Long = 400_000,
    /** 0 means no money limit. It only counts models that have prices entered. */
    val maxCostPerTask: Double = 0.0
)

data class Need(val vision: Boolean, val tools: Boolean = true, val tier: Tier)

data class Candidate(val provider: ProviderConfig, val model: ModelConfig) {
    val ref get() = ModelRef(provider.id, model.id)
    val label get() = "${model.id} · ${provider.name}"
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
        val able = prefs.providers.filter { it.enabled }.flatMap { p -> p.models.map { Candidate(p, it) } }
            .filter { (!need.tools || it.model.tools) && (!need.vision || it.model.vision) }
        // Stable sort: provider priority and the user's model order are kept within a tier.
        val ordered = able.sortedBy { if (it.model.tier == need.tier) 0 else 1 }
        val pinned = prefs.pinned?.let { ref -> ordered.firstOrNull { it.ref == ref } }
        return when {
            prefs.pinned == null -> if (prefs.fallback) ordered else ordered.take(1)
            pinned == null -> if (prefs.fallback) ordered else emptyList()
            else -> if (prefs.fallback) listOf(pinned) + (ordered - pinned) else listOf(pinned)
        }
    }

    /** USD for one reply, or null when the model has no prices entered. */
    fun cost(model: ModelConfig, input: Long, output: Long): Double? {
        val i = model.inputPrice ?: return null
        val o = model.outputPrice ?: return null
        return (input * i + output * o) / 1_000_000.0
    }
}
