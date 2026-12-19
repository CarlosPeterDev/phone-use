package dev.carlospeter.phoneuse

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dev.carlospeter.phoneuse.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** API keys, each encrypted with a key that never leaves Android Keystore. */
class Secrets(context: Context) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    fun put(id: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(value.toByteArray())
        prefs.edit().putString(id, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }

    fun get(id: String): String = runCatching {
        val sealed = Base64.decode(prefs.getString(id, null) ?: return "", Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12)) }
        String(cipher.doFinal(sealed, 12, sealed.size - 12))
    }.getOrDefault("")

    /** Key number [index] of a provider: the first is stored under the provider id itself. */
    private fun slot(id: String, index: Int) = if (index == 0) id else "$id#$index"
    fun getKey(id: String, index: Int) = get(slot(id, index))
    fun putKey(id: String, index: Int, value: String) = put(slot(id, index), value)
    fun removeKeys(id: String) = prefs.all.keys.filter { it == id || it.startsWith("$id#") }.forEach { remove(it) }

    fun has(id: String) = prefs.contains(id)
    fun remove(id: String) = prefs.edit().remove(id).apply()
    fun clear() = prefs.edit().clear().apply()

    private companion object { const val ALIAS = "phoneuse_api_keys" }
}

data class UiPrefs(
    val onboarded: Boolean = false,
    val checkUpdates: Boolean = true,
    /** "system", "light" or "dark". */
    val theme: String = "system",
    val mode: Mode = Mode.REAL,
    /** Standard storage access: folders you pick and the media library. Off until turned on. */
    val files: Boolean = false,
    /** Advanced file management: Android's All files access. Off until turned on. */
    val advancedFiles: Boolean = false,
    /** Fixed storage commands over Wireless debugging. Off until turned on. */
    val adbFiles: Boolean = false,
    /** Address of the online list of free models (a raw GitHub gist). Empty means only the built-in list. */
    val freeListUrl: String = "",
    /** Highest release the user already saw announced, so the banner appears once per version. */
    val seenSetup: Boolean = false
)

/** The user's choices, kept in one private file. Only the app's own screens write it. */
class Settings(context: Context) {
    val secrets = Secrets(context)
    private val file = File(context.filesDir, "settings.json")

    private val saved = runCatching { Json.obj(file.readText()) }.getOrDefault(emptyMap())

    @Suppress("UNCHECKED_CAST")
    private fun map(key: String) = saved[key] as? Map<String, Any?> ?: emptyMap()

    private val _models = MutableStateFlow(readModels(map("models")))
    private val _permissions = MutableStateFlow(PermissionSettings.from(map("permissions")))
    private val _ui = MutableStateFlow(readUi(map("ui")))
    val models: StateFlow<ModelPrefs> = _models
    val permissions: StateFlow<PermissionSettings> = _permissions
    val ui: StateFlow<UiPrefs> = _ui

    fun models(change: (ModelPrefs) -> ModelPrefs) { _models.value = change(_models.value); save() }
    fun permissions(change: (PermissionSettings) -> PermissionSettings) { _permissions.value = change(_permissions.value); save() }
    fun ui(change: (UiPrefs) -> UiPrefs) { _ui.value = change(_ui.value); save() }

    fun addKey(providerId: String, key: String) {
        val p = _models.value.providers.firstOrNull { it.id == providerId } ?: return
        val index = if (secrets.has(providerId)) p.keys.coerceAtLeast(1) else 0
        secrets.putKey(providerId, index, key.trim())
        models { m -> m.copy(providers = m.providers.map { if (it.id == providerId) it.copy(keys = index + 1, keyless = false) else it }) }
    }

    /** Removes key [index] and closes the gap, so the numbers stay 0 until keys-1. */
    fun removeKey(providerId: String, index: Int) {
        val p = _models.value.providers.firstOrNull { it.id == providerId } ?: return
        val all = (0 until p.keys).map { secrets.getKey(providerId, it) }.filterIndexed { i, _ -> i != index }
        secrets.removeKeys(providerId)
        all.forEachIndexed { i, k -> secrets.putKey(providerId, i, k) }
        models { m -> m.copy(
            providers = m.providers.map { if (it.id == providerId) it.copy(keys = all.size) else it },
            flow = m.flow.filter { !(it.providerId == providerId && it.key == index) }.map { if (it.providerId == providerId && it.key > index) it.copy(key = it.key - 1) else it }
        ) }
    }

    fun removeProvider(id: String) {
        secrets.removeKeys(id)
        models { m -> m.copy(providers = m.providers.filter { it.id != id }, pinned = m.pinned?.takeIf { it.providerId != id }, flow = m.flow.filter { it.providerId != id }) }
    }

    fun clearCredentials() {
        secrets.clear()
        models { it.copy(providers = emptyList(), pinned = null) }
    }

    @Synchronized
    private fun save() {
        val m = _models.value
        val u = _ui.value
        val text = Json.write(mapOf(
            "models" to mapOf(
                "providers" to m.providers.map { it.toMap() },
                "pinned" to m.pinned?.let { mapOf("provider" to it.providerId, "model" to it.modelId) },
                "fallback" to m.fallback, "maxSteps" to m.maxSteps, "maxTokens" to m.maxTokensPerTask, "maxCost" to m.maxCostPerTask,
                "flow" to m.flow.map { it.toMap() }, "useFree" to m.useFree, "free" to m.free.map { it.toMap() }
            ),
            "permissions" to _permissions.value.toMap(),
            "ui" to mapOf("onboarded" to u.onboarded, "checkUpdates" to u.checkUpdates, "theme" to u.theme, "mode" to u.mode.name,
                "files" to u.files, "advancedFiles" to u.advancedFiles, "adbFiles" to u.adbFiles, "freeListUrl" to u.freeListUrl, "seenSetup" to u.seenSetup)
        ))
        val temp = File(file.path + ".tmp")
        temp.writeText(text)
        temp.renameTo(file)
    }

    @Suppress("UNCHECKED_CAST")
    private fun readModels(m: Map<String, Any?>): ModelPrefs {
        val pinned = m["pinned"] as? Map<String, Any?>
        val d = ModelPrefs()
        return ModelPrefs(
            (m["providers"] as? List<Map<String, Any?>>).orEmpty().map { ProviderConfig.from(it) },
            pinned?.let { ModelRef(it["provider"] as String, it["model"] as String) },
            m["fallback"] as? Boolean ?: d.fallback,
            (m["maxSteps"] as? Number)?.toInt() ?: d.maxSteps,
            (m["maxTokens"] as? Number)?.toLong() ?: d.maxTokensPerTask,
            (m["maxCost"] as? Number)?.toDouble() ?: d.maxCostPerTask,
            (m["flow"] as? List<Map<String, Any?>>).orEmpty().map { FlowNode.from(it) },
            m["useFree"] as? Boolean ?: false,
            (m["free"] as? List<Map<String, Any?>>).orEmpty().map { ProviderConfig.from(it) }.ifEmpty { FreeModels.builtIn }
        )
    }

    private fun readUi(m: Map<String, Any?>) = UiPrefs(
        m["onboarded"] as? Boolean ?: false,
        m["checkUpdates"] as? Boolean ?: true,
        m["theme"] as? String ?: "system",
        Mode.entries.firstOrNull { it.name == m["mode"] } ?: Mode.REAL,
        m["files"] == true, m["advancedFiles"] == true, m["adbFiles"] == true,
        m["freeListUrl"] as? String ?: "", m["seenSetup"] == true
    )
}
