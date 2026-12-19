package dev.carlospeter.phoneuse.core

/**
 * Small on-device models do not speak the OpenAI tool format. This turns an OpenAI-style chat request into plain text
 * for such a model, and turns the model's text back into an OpenAI-style answer, so the normal agent loop, permission
 * checks and validation still apply to everything the model asks for. Pure Kotlin so it can be unit tested.
 */
object OnDevicePrompt {
    class Prepared(val system: String, val user: String, val hasImages: Boolean)

    fun prepare(requestJson: String): Prepared {
        val req = Json.obj(requestJson)
        val tools = req["tools"].asList().map { it.asMap()["function"].asMap() }
        val sys = StringBuilder()
        var hasImages = false
        val transcript = StringBuilder()
        for (m in req["messages"].asList().map { it.asMap() }) {
            val role = m.str("role")
            val c = m["content"]
            val text = when (c) {
                is String -> c
                is List<*> -> c.joinToString("\n") { part ->
                    val p = part.asMap()
                    if (p.str("type") == "image_url") { hasImages = true; "[image omitted]" } else p.str("text")
                }
                else -> ""
            }
            when (role) {
                "system" -> sys.append(text)
                "user" -> transcript.append("USER: ").append(text).append("\n\n")
                "assistant" -> {
                    val calls = m["tool_calls"].asList().map { it.asMap()["function"].asMap() }
                    if (calls.isNotEmpty()) calls.forEach { transcript.append("YOU CALLED: ").append(it.str("name")).append(' ').append(it.str("arguments")).append("\n\n") }
                    else if (text.isNotBlank()) transcript.append("YOU SAID: ").append(text).append("\n\n")
                }
                "tool" -> transcript.append("TOOL RESULT: ").append(text).append("\n\n")
            }
        }
        if (tools.isNotEmpty()) {
            sys.append("\n\nYou can only act by calling one of these tools:\n")
            for (t in tools) {
                val props = t["parameters"].asMap()["properties"].asMap().keys.joinToString(", ")
                sys.append("- ").append(t.str("name")).append("(").append(props).append("): ").append(t.str("description")).append('\n')
            }
            sys.append("\nReply with ONLY one JSON object and nothing else, in the form {\"tool\":\"<name>\",\"args\":{...}}. Call exactly one tool.")
        }
        transcript.append("Your next reply:")
        return Prepared(sys.toString(), transcript.toString(), hasImages)
    }

    /** The first balanced JSON object in [text], tolerating code fences and chatter around it. */
    fun firstObject(text: String): Map<String, Any?>? {
        var start = text.indexOf('{')
        while (start >= 0) {
            var depth = 0; var inStr = false; var esc = false
            for (i in start until text.length) {
                val ch = text[i]
                if (inStr) { if (esc) esc = false else if (ch == '\\') esc = true else if (ch == '"') inStr = false; continue }
                when (ch) {
                    '"' -> inStr = true
                    '{' -> depth++
                    '}' -> { depth--; if (depth == 0) {
                        runCatching { Json.obj(text.substring(start, i + 1)) }.getOrNull()?.let { return it }
                        break
                    } }
                }
            }
            start = text.indexOf('{', start + 1)
        }
        return null
    }

    /** An OpenAI-style response body for what the model wrote. Unreadable output becomes plain text, never an invented action. */
    fun toResponse(modelText: String, toolNames: Set<String>, promptTokens: Long, outputTokens: Long): String {
        val obj = firstObject(modelText)
        val name = obj?.str("tool").orEmpty()
        val message: Map<String, Any?> =
            if (obj != null && name in toolNames) mapOf(
                "role" to "assistant", "content" to "",
                "tool_calls" to listOf(mapOf("id" to "call_local", "type" to "function",
                    "function" to mapOf("name" to name, "arguments" to Json.write(obj["args"].asMap())))))
            else mapOf("role" to "assistant", "content" to modelText.trim())
        return Json.write(mapOf("choices" to listOf(mapOf("message" to message)),
            "usage" to mapOf("prompt_tokens" to promptTokens, "completion_tokens" to outputTokens)))
    }

    fun toolNames(requestJson: String): Set<String> =
        Json.obj(requestJson)["tools"].asList().map { it.asMap()["function"].asMap().str("name") }.toSet()
}
