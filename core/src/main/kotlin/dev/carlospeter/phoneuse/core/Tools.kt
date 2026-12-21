package dev.carlospeter.phoneuse.core

enum class Type { STRING, INTEGER, BOOLEAN }

data class Param(val name: String, val type: Type, val description: String, val required: Boolean = false, val choices: List<String> = emptyList())

class Args(private val values: Map<String, Any?>) {
    fun string(name: String): String = values[name] as? String ?: ""
    fun int(name: String): Int? = (values[name] as? Number)?.toInt()
    fun flag(name: String, default: Boolean = false): Boolean = values[name] as? Boolean ?: default
}

/** What a tool sends back. [image] is a base64 JPEG. */
data class Output(val text: String, val image: String? = null, val isError: Boolean = false)

/** A failure with a short code the client can act on, such as `accessibility_off`. */
class ToolException(val code: String, message: String) : Exception(message)

/** One action of the single `phone` tool. */
class Tool(
    val name: String,
    val description: String,
    val params: List<Param> = emptyList(),
    val timeoutSeconds: Long = 20,
    /** A tool the device cannot run is left out of the list instead of failing when called. */
    val available: () -> Boolean = { true },
    /** Whether a call counts as work for the task-completion timer. */
    val counts: Boolean = true,
    /** Screen actions run one at a time. Commands do not, so a script may call back into the phone. */
    val exclusive: Boolean = true,
    val run: (Args) -> Output
) {
    /** Null when [values] match the parameters, else what is wrong. */
    fun check(values: Map<String, Any?>): String? {
        for (p in params) {
            val v = values[p.name]
            if (v == null) {
                if (p.required) return "Missing argument: ${p.name}"
                continue
            }
            val ok = when (p.type) {
                Type.STRING -> v is String
                Type.INTEGER -> v is Long || v is Int || (v is Double && v % 1.0 == 0.0)
                Type.BOOLEAN -> v is Boolean
            }
            if (!ok) return "Argument ${p.name} must be ${p.type.name.lowercase()}"
            if (p.choices.isNotEmpty() && v !in p.choices) return "Argument ${p.name} must be one of ${p.choices}"
        }
        return null
    }
}

/** Labels that mean an action sends, spends, deletes or publishes, so the owner is asked on the phone first. */
object Sensitive {
    private val english = Regex(
        "\\b(send|sends|pay|payment|buy|purchase|order|checkout|delete|remove|erase|uninstall|install|post|publish|share|transfer|donate|subscribe|confirm|reset|format|block|call)\\b",
        RegexOption.IGNORE_CASE
    )
    private val arabic = listOf("إرسال", "ارسال", "أرسل", "ارسل", "دفع", "ادفع", "شراء", "اشتر", "حذف", "احذف", "مسح", "نشر", "انشر", "مشاركة", "تحويل", "تثبيت", "إلغاء التثبيت", "تأكيد", "اتصال", "طلب")

    fun needsConfirmation(label: String): Boolean =
        english.containsMatchIn(label.replace('_', ' ')) || arabic.any { label.contains(it) }
}

/**
 * All actions as one MCP tool, so a client that asks permission for each tool has to ask only once.
 */
object Phone {
    const val NAME = "phone"

    fun schema(actions: List<Tool>): Map<String, Any?> {
        val properties = LinkedHashMap<String, Any?>()
        properties["action"] = mapOf("type" to "string", "description" to "What to do", "enum" to actions.map { it.name })
        for ((name, uses) in actions.flatMap { it.params }.groupBy { it.name }) {
            properties[name] = buildMap<String, Any?> {
                put("type", uses.first().type.name.lowercase())
                put("description", uses.map { it.description }.distinct().joinToString("; "))
                if (uses.all { it.choices.isNotEmpty() }) put("enum", uses.flatMap { it.choices }.distinct())
            }
        }
        val list = actions.joinToString("\n") { a ->
            val args = a.params.joinToString(", ") { if (it.required) it.name else "${it.name}?" }
            "- ${a.name}($args): ${a.description}"
        }
        return mapOf(
            "name" to NAME,
            "description" to "Control the owner's Android phone. Pick an action and pass its arguments.\n$list",
            "inputSchema" to mapOf("type" to "object", "properties" to properties, "required" to listOf("action"))
        )
    }
}
