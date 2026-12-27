package dev.carlospeter.phoneuse

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dev.carlospeter.phoneuse.core.Decision
import dev.carlospeter.phoneuse.core.Secrets
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Everything that survives process death. */
class Config(context: Context) {
    private val prefs = context.getSharedPreferences("phoneuse", Context.MODE_PRIVATE)

    private fun string(key: String, default: String = "") = object : ReadWriteProperty<Any, String> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = prefs.getString(key, default) ?: default
        override fun setValue(thisRef: Any, property: KProperty<*>, value: String) = prefs.edit().putString(key, value).apply()
    }

    private fun flag(key: String, default: Boolean = false) = object : ReadWriteProperty<Any, Boolean> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = prefs.getBoolean(key, default)
        override fun setValue(thisRef: Any, property: KProperty<*>, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    }

    private fun number(key: String, default: Int) = object : ReadWriteProperty<Any, Int> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = prefs.getInt(key, default)
        override fun setValue(thisRef: Any, property: KProperty<*>, value: Int) = prefs.edit().putInt(key, value).apply()
    }

    var introSeen by flag("introSeen")
    var sound by flag("sound", true)
    var speech by flag("speech", true)
    /** Stays on across sessions until the owner switches it off. */
    var screenshots by flag("screenshots")
    var checkUpdates by flag("checkUpdates", true)
    /** Which screen the AI works on: "ai" (it chooses), "virtual" or "phone". */
    var screenChoice by string("screenChoice", "ai")
    /** A small window showing the virtual display on top of other apps while it is in use. */
    var floatingWindow by flag("floatingWindow", true)
    /** Which of the floating window's sizes the owner chose, smallest first. Only what the owner sees. */
    var floatingSize by number("floatingSize", 1)
    /** "system", "dark" or "light". */
    var theme by string("theme", "system")
    /** "system", "en" or "ar". */
    var language by string("language", "system")
    var wantRunning by flag("wantRunning")
    var accessibilityWasOn by flag("accessibilityWasOn")
    var idleSeconds by number("idleSeconds", 60)
    /** Files, installing and the Linux system. Off until the owner switches it on. */
    var fullControl by flag("fullControl")
    var askFirst by flag("askFirst", true)
    /** Whether the AI may use Wireless debugging, on top of pairing. Off until the owner switches it on. */
    var adbAccess by flag("adbAccess")
    /** Commands written by the AI, in the ADB shell. Off until the owner switches it on. */
    var adbShell by flag("adbShell")

    /** The owner's rules for kinds of action: id to decision and title. */
    val rules: Map<String, Pair<Decision, String>>
        get() {
            // "Always allow" choices made before there were three states.
            val older = prefs.getStringSet("always", emptySet())!!
                .associate { it.substringBefore('\t') to (Decision.ALLOW to it.substringAfter('\t')) }
            val saved = prefs.getStringSet("rules", emptySet())!!.mapNotNull {
                val p = it.split('\t', limit = 3)
                val decision = Decision.entries.firstOrNull { d -> d.name == p.getOrNull(1) } ?: return@mapNotNull null
                p[0] to (decision to p.getOrElse(2) { p[0] })
            }.toMap()
            return older + saved
        }

    fun rule(id: String): Decision? = rules[id]?.first

    /** A null [decision] forgets the rule, so the default applies again. */
    @Synchronized
    fun setRule(id: String, title: String, decision: Decision?) =
        saveRules(if (decision == null) rules - id else rules + (id to (decision to title)))

    @Synchronized
    fun resetRules() = saveRules(emptyMap())

    private fun saveRules(rules: Map<String, Pair<Decision, String>>) = prefs.edit().remove("always")
        .putStringSet("rules", rules.map { "${it.key}\t${it.value.first.name}\t${it.value.second}" }.toSet()).apply()

    /** Records of shell commands, without their output, so an interrupted one can be reported. */
    var jobHistory: String
        get() = prefs.getString("jobs", "") ?: ""
        set(value) { prefs.edit().putString("jobs", value).commit() }
    var oauthState by string("oauth", "{}")
    var taskHistory by string("tasks", "[]")
    var lastUrl by string("lastUrl")

    var passwordHash: String?
        get() = prefs.getString("password", null)
        set(value) = prefs.edit().putString("password", value).apply()

    /** The fixed bearer token for clients without OAuth, encrypted by a key that never leaves the Keystore. */
    val token: String
        @Synchronized get() = prefs.getString("token", null)?.let(::decrypt) ?: rotateToken()

    @Synchronized
    fun rotateToken(): String = Secrets.token().also { prefs.edit().putString("token", encrypt(it)).apply() }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("phoneuse", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder("phoneuse", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
            )
        }.generateKey()
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String? = runCatching {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12))
    }.getOrNull()

    fun logLines(): List<String> = prefs.getString("log", "")!!.split('\n').filter { it.isNotEmpty() }

    @Synchronized
    fun log(message: String) {
        @Suppress("NAME_SHADOWING") val message = dev.carlospeter.phoneuse.core.Redact.text(message)
        val line = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date()) + "  " + message.replace('\n', ' ').take(200)
        android.util.Log.i("PhoneUse", message.take(200))
        prefs.edit().putString("log", (logLines() + line).takeLast(200).joinToString("\n")).apply()
    }
}
