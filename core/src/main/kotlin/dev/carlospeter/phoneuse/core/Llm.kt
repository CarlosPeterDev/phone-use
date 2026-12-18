package dev.carlospeter.phoneuse.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** A screenshot or attachment, base64 encoded. */
class Image(val base64: String, val mime: String = "image/jpeg")

data class ToolCall(val id: String, val name: String, val args: Map<String, Any?>)
data class ToolResult(val callId: String, val name: String, val text: String, val isError: Boolean = false)

sealed class Message {
    data class User(val text: String, val images: List<Image> = emptyList()) : Message()

    /** [raw] is the provider's own form of the reply, replayed to the same kind of provider so nothing is lost. */
    data class Assistant(val text: String, val calls: List<ToolCall> = emptyList(), val raw: Any? = null, val rawKind: ProviderKind? = null) : Message()

    data class Results(val results: List<ToolResult>, val images: List<Image> = emptyList()) : Message()
}

data class Reply(val message: Message.Assistant, val inputTokens: Long, val outputTokens: Long)

/** [retryOther] says whether another provider might succeed where this one failed. */
class ProviderException(message: String, val status: Int = 0, val retryOther: Boolean = true) : IOException(message)

class HttpResult(val status: Int, val body: String)

fun interface Transport {
    /** [body] null means GET. */
    fun send(url: String, headers: Map<String, String>, body: String?): HttpResult
}

/** HTTPS only. [allowHttpHosts] exists for tests against a local server and is empty in release builds. */
private val LOOPBACK = setOf("localhost", "127.0.0.1", "[::1]")

class UrlTransport(private val allowHttpHosts: Set<String> = emptySet()) : Transport {
    override fun send(url: String, headers: Map<String, String>, body: String?): HttpResult {
        val uri = URI(url)
        // Plain http is accepted only for a server on this phone, where nothing crosses a network.
        if (uri.scheme != "https" && !(uri.scheme == "http" && (uri.host in allowHttpHosts || uri.host in LOOPBACK))) {
            throw ProviderException("Only HTTPS addresses are allowed", retryOther = false)
        }
        val c = uri.toURL().openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20_000
            c.readTimeout = 90_000
            // A redirect could carry the API key to another host.
            c.instanceFollowRedirects = false
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = c.responseCode
            val stream = if (status < 400) c.inputStream else c.errorStream
            return HttpResult(status, stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            c.disconnect()
        }
    }
}

/** A model offered by a provider, as far as its list says. */
data class Listed(val id: String, val tools: Boolean = true, val vision: Boolean = true, val inputPrice: Double? = null, val outputPrice: Double? = null)

class LlmClient(private val provider: ProviderConfig, private val key: String, private val transport: Transport) {
    private val base = provider.baseUrl.trimEnd('/')

    private fun headers(): Map<String, String> = when (provider.kind) {
        ProviderKind.GEMINI -> mapOf("x-goog-api-key" to key)
        ProviderKind.ANTHROPIC -> mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")
        else -> if (key.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer $key")
    }

    private fun exchange(url: String, body: String?): Map<String, Any?> {
        val result = try {
            transport.send(url, headers(), body)
        } catch (e: ProviderException) {
            throw e
        } catch (e: IOException) {
            throw ProviderException("Could not reach ${provider.name}: ${e.message ?: e.javaClass.simpleName}")
        }
        if (result.status !in 200..299) {
            val detail = runCatching { Json.obj(result.body)["error"].let { (it as? String) ?: it.asMap().str("message") } }.getOrNull()
            val text = (detail?.takeIf { it.isNotBlank() } ?: "request failed").take(300).let { if (key.length > 6) it.replace(key, "•••") else it }
            throw ProviderException("${provider.name} (${result.status}): $text", result.status)
        }
        return runCatching { Json.obj(result.body) }.getOrElse { throw ProviderException("${provider.name} sent an unreadable reply") }
    }

    /** The models the key can use. Also serves as the connection test. */
    fun listModels(): List<Listed> = when (provider.kind) {
        ProviderKind.GEMINI -> exchange("$base/models?pageSize=200", null)["models"].asList().map { it.asMap() }
            .filter { "generateContent" in it["supportedGenerationMethods"].asList() }
            .map { Listed(it.str("name").removePrefix("models/")) }
        ProviderKind.OPENROUTER -> exchange("$base/models", null)["data"].asList().map { it.asMap() }.map { m ->
            val price = m["pricing"].asMap()
            Listed(
                m.str("id"),
                tools = "tools" in m["supported_parameters"].asList(),
                vision = "image" in m["architecture"].asMap()["input_modalities"].asList(),
                inputPrice = price.str("prompt").toDoubleOrNull()?.takeIf { it >= 0 }?.times(1_000_000),
                outputPrice = price.str("completion").toDoubleOrNull()?.takeIf { it >= 0 }?.times(1_000_000)
            )
        }
        ProviderKind.ANTHROPIC -> exchange("$base/models?limit=100", null)["data"].asList().map { Listed(it.asMap().str("id")) }
        else -> exchange("$base/models", null)["data"].asList().map { Listed(it.asMap().str("id")) }
    }.filter { it.id.isNotBlank() }

    fun chat(model: String, system: String, messages: List<Message>, tools: List<ToolSpec>): Reply = when (provider.kind) {
        ProviderKind.GEMINI -> gemini(model, system, messages, tools)
        ProviderKind.ANTHROPIC -> anthropic(model, system, messages, tools)
        else -> openAi(model, system, messages, tools)
    }

    private fun openAi(model: String, system: String, messages: List<Message>, tools: List<ToolSpec>): Reply {
        fun content(text: String, images: List<Image>): Any =
            if (images.isEmpty()) text else listOf(mapOf("type" to "text", "text" to text)) +
                images.map { mapOf("type" to "image_url", "image_url" to mapOf("url" to "data:${it.mime};base64,${it.base64}")) }

        val out = mutableListOf<Any?>(mapOf("role" to "system", "content" to system))
        for (m in messages) when (m) {
            is Message.User -> out.add(mapOf("role" to "user", "content" to content(m.text, m.images)))
            is Message.Assistant -> out.add(
                if (m.rawKind == provider.kind && m.raw != null) m.raw else buildMap {
                    put("role", "assistant")
                    put("content", m.text)
                    if (m.calls.isNotEmpty()) put("tool_calls", m.calls.map {
                        mapOf("id" to it.id, "type" to "function", "function" to mapOf("name" to it.name, "arguments" to Json.write(it.args)))
                    })
                }
            )
            is Message.Results -> {
                m.results.forEach { out.add(mapOf("role" to "tool", "tool_call_id" to it.callId, "content" to it.text)) }
                if (m.images.isNotEmpty()) out.add(mapOf("role" to "user", "content" to content("Screenshot of the current screen.", m.images)))
            }
        }
        val request = buildMap {
            put("model", model)
            put("messages", out)
            if (tools.isNotEmpty()) put("tools", tools.map {
                mapOf("type" to "function", "function" to mapOf("name" to it.name, "description" to it.description, "parameters" to it.schema()))
            })
            put(if (provider.kind == ProviderKind.OPENAI) "max_completion_tokens" else "max_tokens", 4096)
        }
        val reply = exchange("$base/chat/completions", Json.write(request))
        val message = reply["choices"].asList().firstOrNull().asMap()["message"].asMap()
        if (message.isEmpty()) throw ProviderException("${provider.name} returned no answer")
        val calls = message["tool_calls"].asList().mapIndexed { n, c ->
            val call = c.asMap()
            val f = call["function"].asMap()
            // Unreadable arguments become empty, so validation reports them back to the model.
            val args = runCatching { Json.obj(f.str("arguments").ifBlank { "{}" }) }.getOrDefault(emptyMap())
            ToolCall(call.str("id").ifBlank { "call_$n" }, f.str("name"), args)
        }
        val usage = reply["usage"].asMap()
        return Reply(Message.Assistant(message.str("content"), calls, message, provider.kind), usage.long("prompt_tokens"), usage.long("completion_tokens"))
    }

    private fun anthropic(model: String, system: String, messages: List<Message>, tools: List<ToolSpec>): Reply {
        fun image(i: Image) = mapOf("type" to "image", "source" to mapOf("type" to "base64", "media_type" to i.mime, "data" to i.base64))
        fun text(t: String) = mapOf("type" to "text", "text" to t)
        val out = messages.map { m ->
            when (m) {
                is Message.User -> mapOf("role" to "user", "content" to m.images.map(::image) + text(m.text))
                is Message.Assistant -> mapOf(
                    "role" to "assistant",
                    "content" to if (m.rawKind == ProviderKind.ANTHROPIC && m.raw != null) m.raw else
                        (if (m.text.isNotBlank()) listOf(text(m.text)) else emptyList()) +
                            m.calls.map { mapOf("type" to "tool_use", "id" to it.id, "name" to it.name, "input" to it.args) }
                )
                is Message.Results -> mapOf(
                    "role" to "user",
                    "content" to m.results.map {
                        mapOf("type" to "tool_result", "tool_use_id" to it.callId, "content" to it.text, "is_error" to it.isError)
                    } + m.images.map(::image)
                )
            }
        }
        val request = buildMap {
            put("model", model)
            put("max_tokens", 4096)
            put("system", system)
            put("messages", out)
            if (tools.isNotEmpty()) put("tools", tools.map { mapOf("name" to it.name, "description" to it.description, "input_schema" to it.schema()) })
        }
        val reply = exchange("$base/messages", Json.write(request))
        val blocks = reply["content"].asList()
        if (blocks.isEmpty()) throw ProviderException("${provider.name} returned no answer")
        val said = blocks.map { it.asMap() }.filter { it.str("type") == "text" }.joinToString("\n") { it.str("text") }
        val calls = blocks.map { it.asMap() }.filter { it.str("type") == "tool_use" }
            .map { ToolCall(it.str("id"), it.str("name"), it["input"].asMap()) }
        val usage = reply["usage"].asMap()
        return Reply(Message.Assistant(said, calls, blocks, ProviderKind.ANTHROPIC), usage.long("input_tokens"), usage.long("output_tokens"))
    }

    private fun gemini(model: String, system: String, messages: List<Message>, tools: List<ToolSpec>): Reply {
        fun image(i: Image) = mapOf("inlineData" to mapOf("mimeType" to i.mime, "data" to i.base64))
        val out = messages.map { m ->
            when (m) {
                is Message.User -> mapOf("role" to "user", "parts" to listOf(mapOf("text" to m.text)) + m.images.map(::image))
                is Message.Assistant ->
                    if (m.rawKind == ProviderKind.GEMINI && m.raw != null) m.raw else mapOf(
                        "role" to "model",
                        "parts" to (if (m.text.isNotBlank()) listOf(mapOf("text" to m.text)) else emptyList()) + m.calls.mapIndexed { n, c ->
                            buildMap<String, Any> {
                                put("functionCall", mapOf("name" to c.name, "args" to c.args))
                                // Gemini requires a signature on replayed calls; this documented value covers calls made by another model.
                                if (n == 0) put("thoughtSignature", "skip_thought_signature_validator")
                            }
                        }
                    )
                is Message.Results -> mapOf(
                    "role" to "user",
                    "parts" to m.results.map {
                        mapOf("functionResponse" to mapOf("name" to it.name, "response" to mapOf((if (it.isError) "error" else "result") to it.text)))
                    } + m.images.map(::image)
                )
            }
        }
        val request = buildMap {
            put("systemInstruction", mapOf("parts" to listOf(mapOf("text" to system))))
            put("contents", out)
            if (tools.isNotEmpty()) put("tools", listOf(mapOf("functionDeclarations" to tools.map { t ->
                buildMap {
                    put("name", t.name)
                    put("description", t.description)
                    if (t.params.isNotEmpty()) put("parameters", t.schema(strict = false))
                }
            })))
        }
        val reply = exchange("$base/models/$model:generateContent", Json.write(request))
        val content = reply["candidates"].asList().firstOrNull().asMap()["content"].asMap()
        val parts = content["parts"].asList().map { it.asMap() }
        if (parts.isEmpty()) throw ProviderException("${provider.name} returned no answer")
        val said = parts.filter { !it.bool("thought") }.joinToString("") { it.str("text") }
        val calls = parts.mapNotNull { it["functionCall"]?.asMap() }
            .mapIndexed { n, f -> ToolCall("g${messages.size}_$n", f.str("name"), f["args"].asMap()) }
        val usage = reply["usageMetadata"].asMap()
        return Reply(
            Message.Assistant(said, calls, content, ProviderKind.GEMINI),
            usage.long("promptTokenCount"), usage.long("candidatesTokenCount") + usage.long("thoughtsTokenCount")
        )
    }
}
