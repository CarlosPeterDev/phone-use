package dev.carlospeter.phoneuse

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import dev.carlospeter.phoneuse.core.HttpServer
import dev.carlospeter.phoneuse.core.Mcp
import dev.carlospeter.phoneuse.core.Secrets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update
import kotlin.concurrent.thread

data class Session(
    val running: Boolean = false,
    val paused: Boolean = false,
    /** Allowed again for every session; never remembered. */
    val port: Int = 0,
    val url: String? = null,
    val since: Long = 0,
    /** When the public address last answered, or 0 if it has not yet. */
    val reachableAt: Long = 0,
    val online: Boolean = true,
    val problem: String? = null
)

/** Keeps the local MCP server and its tunnel alive while the owner's session runs. */
class BridgeService : Service() {
    private var server: HttpServer? = null
    private var tunnel: Tunnel? = null
    private var linux: Linux? = null
    @Volatile private var checker: Thread? = null
    private var network: ConnectivityManager.NetworkCallback? = null
    private val app get() = application as App

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A null intent means Android recreated the service after killing the process.
        if (intent?.action == STOP) {
            app.config.log(intent.getStringExtra("reason") ?: "Stopped")
            app.config.wantRunning = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == SHOW_SCREEN && server != null) {
            app.virtual.windowHidden.value = false
            FloatingScreen.shown.value++
            return START_STICKY
        }
        if (!app.config.wantRunning) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val type = when {
                Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                else -> 0
            }
            ServiceCompat.startForeground(this, 1, notification(), type)
        } catch (e: Exception) {
            app.config.log("Android refused to start the session: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        if (server == null) {
            if (intent == null) app.config.log("Restarted by Android after the app was killed")
            start(intent?.getBooleanExtra("tunnel", true) ?: true)
        }
        return START_STICKY
    }

    private fun start(useTunnel: Boolean) {
        val config = app.config
        // New every session, and only ever handed to the phone's own Linux.
        val local = Secrets.token()
        val system = Linux(this, { state.value.port }, local)
        linux = system
        val mcp = Mcp(
            DeviceTools(this, system).all(), app.oauth, app.tracker,
            { Secrets.sha256(config.token) }, { state.value.url }, BuildConfig.VERSION_NAME, config::log,
            localToken = { local }, gate = app.gate,
            // Positions on the virtual display have nothing to do with what is in front on the phone.
            front = { if (app.config.screenChoice == "virtual") null else ScreenService.running.value?.root()?.packageName?.toString() }
        )
        val s = HttpServer(mcp::handle)
        val port = try {
            s.start((8765..8774).toList())
        } catch (e: Exception) {
            config.log(e.message ?: "The local server did not start")
            state.value = Session(problem = "The local server did not start: ${e.message}")
            config.wantRunning = false
            stopSelf()
            return
        }
        server = s
        state.value = Session(running = true, port = port, since = System.currentTimeMillis())
        config.log("Session started on 127.0.0.1:$port")
        watchNetwork()
        // The notification offers to bring the floating window back while it is hidden.
        screenWatch = CoroutineScope(Dispatchers.Main).apply {
            launch { combine(app.virtual.live, app.virtual.windowHidden) { live, hidden -> live && hidden }.collect { refresh() } }
        }
        if (useTunnel) {
            tunnel = Tunnel(this, port, config::log, ::address) { problem ->
                state.update { it.copy(problem = problem) }
                refresh()
            }.also { it.start() }
        }
        checker = thread(isDaemon = true, name = "phoneuse-health") {
            val self = Thread.currentThread()
            var wait = 3_000L
            var missed = 0
            while (checker === self) {
                // An interrupt means the address changed: check again from the short wait.
                try { Thread.sleep(wait) } catch (e: InterruptedException) { wait = 3_000L; continue }
                val url = state.value.url
                wait = 3_000L
                if (url == null) {
                    missed = 0
                } else if (Tunnel.reachable(url)) {
                    missed = 0
                    state.update { if (it.url == url) it.copy(reachableAt = System.currentTimeMillis(), problem = null) else it }
                    wait = 60_000L
                } else if (state.value.reachableAt > 0 && state.value.online) {
                    // It used to answer. Say so after several misses, rather than showing it as connected for ever.
                    // The tunnel is left running: restarting it would give a new address and break the connector.
                    if (++missed >= 3) {
                        app.config.log("The public address stopped answering")
                        state.update { if (it.url == url) it.copy(reachableAt = 0, problem = UNREACHABLE) else it }
                        missed = 0
                    } else wait = 10_000L
                }
            }
        }
    }

    private fun address(url: String?) {
        state.update { it.copy(url = url, reachableAt = 0, problem = if (url != null) null else it.problem) }
        checker?.interrupt()
        val config = app.config
        if (url != null && url != config.lastUrl) {
            if (config.lastUrl.isNotEmpty()) {
                getSystemService(NotificationManager::class.java).notify(
                    4, Notification.Builder(this, App.ALERTS).setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle("New connector address")
                        .setContentText("Remove the old connector in your AI app and add the new one.")
                        .setContentIntent(openApp(this, "connect")).setAutoCancel(true).build()
                )
            }
            config.lastUrl = url
        }
        refresh()
    }

    private fun watchNetwork() {
        val manager = getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) {
                state.update { it.copy(online = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) }
            }

            override fun onLost(n: Network) {
                state.update { it.copy(online = false) }
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        network = callback
    }

    private var screenWatch: CoroutineScope? = null

    private fun refresh() {
        if (state.value.running) getSystemService(NotificationManager::class.java).notify(1, notification())
    }

    private fun notification(): Notification {
        val s = state.value
        val builder = Notification.Builder(this, App.SESSION)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Phone Use session is running")
            .setContentText(s.url ?: s.problem ?: "Getting an address…")
            .setOngoing(true)
            .setContentIntent(openApp(this, "home"))
            .addAction(
                Notification.Action.Builder(null, "Stop", PendingIntent.getService(
                    this, 1, Intent(this, BridgeService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE
                )).build()
            )
        if (app.virtual.live.value && app.virtual.windowHidden.value && app.config.floatingWindow) builder.addAction(
            Notification.Action.Builder(null, tr("Show AI screen"), PendingIntent.getService(
                this, 6, Intent(this, BridgeService::class.java).setAction(SHOW_SCREEN), PendingIntent.FLAG_IMMUTABLE
            )).build()
        )
        return builder.build()
    }


    override fun onDestroy() {
        screenWatch?.cancel()
        checker = null
        tunnel?.stop()
        server?.stop()
        server = null
        network?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        app.gate.cancel()
        app.tracker.stop()
        linux?.stopAll()
        app.jobs.cancelAll()
        app.virtual.let { screen -> thread { screen.close() } }
        state.value = Session()
        if (app.config.wantRunning) {
            getSystemService(NotificationManager::class.java).notify(
                5, Notification.Builder(this, App.ALERTS).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("The session ended unexpectedly").setContentText("Tap to start it again.")
                    .setContentIntent(openApp(this, "home")).setAutoCancel(true).build()
            )
        }
        super.onDestroy()
    }

    companion object {
        private const val STOP = "stop"
        private const val SHOW_SCREEN = "show_screen"
        private const val UNREACHABLE = "The public address stopped answering. Check the internet; if it stays, stop and start the session for a new address."
        val state = MutableStateFlow(Session())

        fun start(context: Context, tunnel: Boolean = true) {
            (context.applicationContext as App).config.wantRunning = true
            context.startForegroundService(Intent(context, BridgeService::class.java).putExtra("tunnel", tunnel))
        }

        fun stop(context: Context, reason: String = "Stopped by the owner") {
            (context.applicationContext as App).config.wantRunning = false
            if (state.value.running) {
                context.startService(Intent(context, BridgeService::class.java).setAction(STOP).putExtra("reason", reason))
            }
        }
    }
}
