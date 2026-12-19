package dev.carlospeter.phoneuse

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import dev.carlospeter.phoneuse.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** What the last look at the online list found. */
data class FreeListState(val busy: Boolean = false, val updated: String = "", val message: String = "", val checkedAt: Long = 0)

class PhoneUseApp : Application() {
    lateinit var settings: Settings
        private set
    lateinit var tasks: TaskController
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _update = MutableStateFlow<Update?>(null)
    /** A newer official release found when the app was opened, or null. */
    val update: StateFlow<Update?> = _update
    private val _free = MutableStateFlow(FreeListState())
    val freeList: StateFlow<FreeListState> = _free
    private val _local = MutableStateFlow(LocalModels.builtIn)
    /** Models that can be downloaded to run on the phone: the built-in two, plus the online list's. */
    val localModels: StateFlow<List<LocalModel>> = _local
    private var lastOpen = 0L

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(CHANNEL_TASK, "Running task", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CHANNEL_ATTENTION, "Approvals and results", NotificationManager.IMPORTANCE_HIGH)
        ))
        settings = Settings(this)
        tasks = TaskController(this, settings) { _local.value }
        UpdateWorker.schedule(this, settings.ui.value.checkUpdates)
        // Start from the last list that worked, so the app is complete even offline.
        runCatching { File(filesDir, "free-list.json").takeIf { it.isFile }?.readText()?.let(::apply) }
    }

    /** Called every time the app comes to the front: looks for a new release and a new list of free models. */
    fun opened() {
        val now = System.currentTimeMillis()
        if (now - lastOpen < 60_000) return
        lastOpen = now
        if (settings.ui.value.checkUpdates) scope.launch { _update.value = runCatching { Updater.check() }.getOrNull() }
        refreshFreeList()
    }

    private fun apply(json: String): FreeList.Result {
        val parsed = FreeList.parse(json)
        settings.models { m ->
            val keepEnabled = m.free.associate { it.id to it.enabled }
            m.copy(free = FreeModels.merge(FreeModels.builtIn, parsed.providers).map { p -> keepEnabled[p.id]?.let { p.copy(enabled = it) } ?: p })
        }
        if (parsed.local.isNotEmpty()) _local.value = (parsed.local + LocalModels.builtIn.filter { b -> parsed.local.none { it.id == b.id } })
        return parsed
    }

    fun refreshFreeList() {
        val url = effectiveListUrl(settings.ui.value.freeListUrl)
        if (url.isBlank()) { _free.value = FreeListState(message = "Using the built-in list. Add the address of an online list to keep it fresh."); return }
        scope.launch {
            _free.value = _free.value.copy(busy = true)
            _free.value = runCatching {
                val text = withContext(Dispatchers.IO) { download(url) }
                val result = apply(text)
                File(filesDir, "free-list.json").writeText(text)
                FreeListState(false, result.updated, "Loaded ${result.providers.size} providers" +
                    if (result.skipped.isEmpty()) "." else ". Skipped ${result.skipped.size}: ${result.skipped.first()}", System.currentTimeMillis())
            }.getOrElse { FreeListState(false, _free.value.updated, "Could not load the online list (${it.message}). Using the last good copy.", System.currentTimeMillis()) }
        }
    }

    companion object {
        const val CHANNEL_TASK = "task"
        const val CHANNEL_ATTENTION = "attention"
        private val hosts = setOf("gist.githubusercontent.com", "raw.githubusercontent.com")

        /** The maintainer's online list, used when the person has not chosen another. */
        const val DEFAULT_LIST_URL = "https://gist.githubusercontent.com/CarlosPeterDev/f25d4914cfb058af2225c476e9109e37/raw/free-models.json"
        const val LIST_OFF = "-"

        /** Blank means the default list, "-" means built-in only, anything else is the person's own address. */
        fun effectiveListUrl(saved: String): String = when (saved.trim()) { "" -> DEFAULT_LIST_URL; LIST_OFF -> ""; else -> saved.trim() }

        /** Why a list address cannot be used, or null. Only GitHub's raw file hosts are accepted. */
        fun checkListUrl(url: String): String? {
            if (url.isBlank()) return null
            Urls.checkBase(url)?.let { return it }
            val uri = java.net.URI(url.trim())
            return if (uri.scheme == "https" && uri.host in hosts) null else "Use the Raw address of a gist or file on GitHub (it starts with https://gist.githubusercontent.com/)."
        }

        private fun download(url: String): String {
            checkListUrl(url)?.let { throw java.io.IOException(it) }
            val c = URL(url.trim()).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000; c.readTimeout = 15_000; c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "PhoneUse/${BuildConfig.VERSION_NAME}")
                if (c.responseCode != 200) throw java.io.IOException("GitHub answered ${c.responseCode}")
                val out = java.io.ByteArrayOutputStream()
                c.inputStream.use { input ->
                    val buffer = ByteArray(8192)
                    while (out.size() <= 300_000) { val n = input.read(buffer); if (n < 0) break; out.write(buffer, 0, n) }
                }
                val bytes = out.toByteArray()
                if (bytes.size > 300_000) throw java.io.IOException("The list is larger than 300 KB")
                return String(bytes)
            } finally { c.disconnect() }
        }
    }
}
