package dev.carlospeter.phoneuse

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import dev.carlospeter.phoneuse.core.*
import dev.carlospeter.phoneuse.device.RealScreen
import dev.carlospeter.phoneuse.device.ScreenService
import dev.carlospeter.phoneuse.device.AppUsage
import dev.carlospeter.phoneuse.device.MediaStorage
import dev.carlospeter.phoneuse.device.SafStorage
import dev.carlospeter.phoneuse.device.adb.AdbLink
import android.os.Environment
import dev.carlospeter.phoneuse.device.VirtualScreen
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** What the running task is waiting for the user to decide. */
sealed class Waiting {
    class Approve(val request: Approval, val answer: CompletableDeferred<Boolean>) : Waiting()
    class Question(val taskId: String, val question: String, val answer: CompletableDeferred<String>) : Waiting()
}

/** Owns the one running task. It lives as long as the process; [AgentService] keeps the process alive. */
class TaskController(private val context: Context, private val settings: Settings, private val localCatalog: () -> List<dev.carlospeter.phoneuse.core.LocalModel> = { emptyList() }) : UserLink {
    val store = TaskStore(File(context.filesDir, "tasks"))
    val saf = SafStorage(context)
    val media = MediaStorage(context)
    private val allFiles = LocalStorage({
        if (Environment.isExternalStorageManager()) mapOf("Storage" to Environment.getExternalStorageDirectory()) else emptyMap()
    })
    /** Each way into storage is used only while the user has switched it on. */
    val files = FileManager(
        CompositeStorage {
            val ui = settings.ui.value
            buildList {
                if (ui.files) { add(saf); add(media) }
                if (ui.advancedFiles) add(allFiles)
            }
        },
        OperationLog(File(context.filesDir, "file-operations.json"))
    )
    private val system = object : SystemStorage {
        override fun appStorage() = if (settings.ui.value.files) AppUsage.report(context) else throw DeviceException("File management is turned off.")
        override fun adbUnavailable() = when {
            !settings.ui.value.adbFiles -> "ADB file access is turned off under Files."
            !AdbLink.paired(context) -> "PhoneUse is not paired with Wireless debugging."
            else -> null
        }
        override fun adb(command: String) = AdbLink.shell(context, command)
    }
    val real = RealScreen(context)
    val virtual = VirtualScreen(context)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    @Volatile private var pause = false
    private var allowHttp = emptySet<String>()

    private val _tasks: MutableStateFlow<List<Task>>
    val tasks: StateFlow<List<Task>>
    private val _waiting = MutableStateFlow<Waiting?>(null)
    val waiting: StateFlow<Waiting?> = _waiting
    private val _running = MutableStateFlow<String?>(null)
    /** The id of the task being worked on, if any. */
    val running: StateFlow<String?> = _running

    init {
        // Anything still marked running belongs to a process that no longer exists.
        store.recover()
        // Copies cut off by a restart are marked and their half-written files removed.
        scope.launch(Dispatchers.IO) { runCatching { files.recover() } }
        _tasks = MutableStateFlow(store.all())
        tasks = _tasks
        if (BuildConfig.DEBUG) allowHttp = setOf("10.0.2.2")
    }

    /** Models and keys that just failed, shared by every task so a rate limit is remembered. */
    private val cooling = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val onDevice by lazy { OnDeviceTransport(context) { localCatalog().filter { LocalModelStore.downloaded(context, it) } } }

    fun client(provider: ProviderConfig, keyIndex: Int = 0) =
        if (provider.id == LOCAL_ID) LlmClient(provider, "", onDevice)
        else LlmClient(provider, if (provider.keyless) provider.anonKey else settings.secrets.getKey(provider.id, keyIndex), UrlTransport(allowHttp))

    /** The saved model choices plus, last, every model downloaded to this phone. Private by nature, so it is never excluded. */
    private fun modelPrefs(): ModelPrefs {
        val prefs = settings.models.value
        val ready = localCatalog().filter { LocalModelStore.downloaded(context, it) }
        if (ready.isEmpty()) return prefs
        val provider = ProviderConfig(LOCAL_ID, ProviderKind.COMPATIBLE, "On this phone", "http://localhost/local", true,
            ready.map { ModelConfig(it.id, tools = true, vision = false, tier = Tier.FAST) }, keyless = true, keys = 0, logsPrompts = false, source = "local")
        return prefs.copy(providers = prefs.providers + provider,
            flow = if (prefs.flow.isEmpty()) prefs.flow else prefs.flow + ready.map { FlowNode(LOCAL_ID, it.id) })
    }

    private fun publish(task: Task) {
        if (task.id == _running.value || task.status == Status.PAUSED) {
            val line = task.steps.lastOrNull { it.kind != StepKind.ERROR }?.text ?: "Working…"
            val paused = task.status == Status.PAUSED
            Handler(Looper.getMainLooper()).post { ScreenService.current?.setStatus(if (paused) "Paused. Do what you need, then Continue." else line.take(120), paused) }
        }
        val list = _tasks.value
        _tasks.value = if (list.any { it.id == task.id }) list.map { if (it.id == task.id) task else it } else listOf(task) + list
    }

    /** Returns false when another task is still running. */
    @Synchronized
    fun start(request: String, images: List<Image> = emptyList()): Boolean {
        if (request.isBlank() || job?.isActive == true) return false
        val previous = _tasks.value.firstOrNull { it.status.finished && System.currentTimeMillis() - it.created < 30 * 60_000 }
        val earlier = previous?.let { "User asked: ${it.request.take(500)}\nOutcome (${it.status.label}): ${it.result.ifBlank { it.error }.take(1000)}" } ?: ""
        val task = store.save(Task.create(request, settings.ui.value.mode, System.currentTimeMillis()))
        publish(task)
        launch(task, earlier, images)
        return true
    }

    @Synchronized
    fun resume(id: String): Boolean {
        if (job?.isActive == true) return false
        val task = store.load(id)?.takeIf { it.status == Status.PAUSED } ?: return false
        launch(task, "", emptyList())
        return true
    }

    private fun launch(task: Task, earlier: String, images: List<Image>) {
        pause = false
        _running.value = task.id
        val agent = Agent(
            store, { p, i -> client(p, i) }, if (task.mode == Mode.REAL) real else virtual, files, system, this,
            ::modelPrefs, { settings.permissions.value }, context.packageName,
            pauseRequested = { pause }, onUpdate = ::publish, cooling = cooling,
            web = UrlTransport(emptySet()), phoneInfo = ::phoneInfo
        )
        AgentService.start(context)
        job = scope.launch {
            if (task.mode == Mode.REAL) withContext(Dispatchers.Main) { ScreenService.current?.showControls(::pause, { resume(task.id) }) { stop(task.id) } }
            try {
                agent.run(task, earlier, images)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PhoneUse", "task failed", e)
                store.load(task.id)?.takeIf { !it.status.finished }?.let {
                    publish(store.save(it.copy(status = Status.FAILED, error = "PhoneUse hit an error: ${e.javaClass.simpleName}")))
                }
            } finally {
                _waiting.value = null
                _running.value = null
                // A paused task keeps its bar so the user can do something on the phone and press Continue.
                val paused = store.load(task.id)?.status == Status.PAUSED && task.mode == Mode.REAL
                withContext(NonCancellable + Dispatchers.Main) { if (!paused) ScreenService.current?.hideControls() }
            }
        }
    }

    private fun phoneInfo(): String {
        val battery = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.let { it.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / it.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) } ?: -1
        val plugged = (battery?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val net = when {
            caps == null -> "offline"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            else -> "connected"
        }
        val free = android.os.StatFs(context.filesDir.path).availableBytes / (1 shl 20)
        return "Battery ${if (level >= 0) "$level%" else "unknown"}${if (plugged) ", charging" else ""}; network: $net; free storage: $free MB; Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}); ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
    }

    fun pause() { pause = true }

    fun stop(id: String) {
        Handler(Looper.getMainLooper()).post { if (_running.value != id) ScreenService.current?.hideControls() }
        val active = job?.takeIf { _running.value == id }
        scope.launch {
            active?.cancelAndJoin()
            val task = store.load(id) ?: return@launch
            if (!task.status.finished) {
                publish(store.save(task.to(Status.CANCELLED).copy(
                    error = "Stopped by you.", inFlight = "",
                    steps = task.steps + Step(StepKind.INFO, "Stopped by you", System.currentTimeMillis())
                )))
            }
        }
    }

    fun delete(id: String) {
        if (_running.value == id) return
        store.delete(id)
        _tasks.value = _tasks.value.filter { it.id != id }
    }

    fun clearHistory() {
        _tasks.value.filter { it.id != _running.value }.forEach { delete(it.id) }
    }

    override suspend fun approve(request: Approval): Boolean {
        val answer = CompletableDeferred<Boolean>()
        _waiting.value = Waiting.Approve(request, answer)
        try { return answer.await() } finally { _waiting.value = null }
    }

    override suspend fun ask(taskId: String, question: String): String {
        val answer = CompletableDeferred<String>()
        _waiting.value = Waiting.Question(taskId, question, answer)
        try { return answer.await() } finally { _waiting.value = null }
    }

    fun decide(yes: Boolean, taskId: String? = null) {
        val w = _waiting.value as? Waiting.Approve ?: return
        // A button left over from an earlier task must not answer a newer question.
        if (taskId == null || w.request.taskId == taskId) w.answer.complete(yes)
    }

    fun reply(text: String) { (_waiting.value as? Waiting.Question)?.answer?.complete(text) }
}

const val LOCAL_ID = "on-this-phone"
