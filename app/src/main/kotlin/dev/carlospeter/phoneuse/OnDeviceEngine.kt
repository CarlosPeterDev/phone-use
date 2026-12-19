package dev.carlospeter.phoneuse

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import dev.carlospeter.phoneuse.core.HttpResult
import dev.carlospeter.phoneuse.core.Json
import dev.carlospeter.phoneuse.core.LocalModel
import dev.carlospeter.phoneuse.core.OnDevicePrompt
import dev.carlospeter.phoneuse.core.ProviderException
import dev.carlospeter.phoneuse.core.Transport
import java.io.File

/**
 * Runs a downloaded model on this phone with LiteRT-LM. Nothing leaves the phone. It looks like an OpenAI-style server to the
 * rest of the app, so the agent loop, permission checks and argument validation are exactly the same as for online models.
 */
class OnDeviceTransport(private val context: Context, private val models: () -> List<LocalModel>) : Transport {
    private var engine: Engine? = null
    private var loaded: String? = null

    @Synchronized
    override fun send(url: String, headers: Map<String, String>, body: String?): HttpResult {
        if (body == null) return HttpResult(200, Json.write(mapOf("data" to models().map { mapOf("id" to it.id) })))
        val id = Json.obj(body).let { (it["model"] as? String).orEmpty() }
        val model = models().firstOrNull { it.id == id } ?: throw ProviderException("Unknown on-device model $id", retryOther = true)
        val file: File = LocalModelStore.file(context, model)
        if (!LocalModelStore.downloaded(context, model)) throw ProviderException("${model.name} is not downloaded", retryOther = true)
        val prepared = OnDevicePrompt.prepare(body)
        try {
            val e = engineFor(model, file)
            val conversation = e.createConversation(ConversationConfig(systemInstruction = Contents.of(prepared.system)))
            val text = try { conversation.sendMessage(prepared.user).toString() } finally { conversation.close() }
            // Token counts are estimates (about four characters each); the phone has no bill, but limits still apply.
            val reply = OnDevicePrompt.toResponse(text, OnDevicePrompt.toolNames(body), (prepared.system.length + prepared.user.length) / 4L, text.length / 4L)
            return HttpResult(200, reply)
        } catch (t: ProviderException) {
            throw t
        } catch (t: Throwable) {
            close()
            throw ProviderException("On-device model failed: ${t.message ?: t.javaClass.simpleName}", retryOther = true)
        }
    }

    private fun engineFor(model: LocalModel, file: File): Engine {
        if (loaded == model.id) engine?.let { return it }
        close()
        // GPU is tried first; if this phone cannot use it, fall back to the CPU.
        val e = runCatching { Engine(EngineConfig(modelPath = file.path, backend = Backend.GPU())).also { it.initialize() } }
            .getOrElse { Engine(EngineConfig(modelPath = file.path, backend = Backend.CPU())).also { it.initialize() } }
        engine = e; loaded = model.id
        return e
    }

    @Synchronized
    fun close() { runCatching { engine?.close() }; engine = null; loaded = null }
}
