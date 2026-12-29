package dev.carlospeter.phoneuse.adb

import android.content.Context
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.util.Log
import dev.carlospeter.phoneuse.App
import dev.carlospeter.phoneuse.core.AdbCommands
import dev.carlospeter.phoneuse.core.Attempt
import dev.carlospeter.phoneuse.core.LinkKeeper
import dev.carlospeter.phoneuse.core.LinkState
import dev.carlospeter.phoneuse.core.ShellProtocol
import dev.carlospeter.phoneuse.core.ToolException
import io.github.muntashirakon.adb.AdbAuthenticationFailedException
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.android.AdbMdns
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

enum class LinkProblem(val message: String) {
    NO_WIRELESS_DEBUGGING("Wireless debugging is off."),
    NOT_PAIRED("This phone no longer trusts Phone Use. Pair again."),
    PAIRING_FAILED("Pairing failed. Check the code."),
    HELPER_FAILED("The helper did not start on this phone.")
}

/** The shell identity Android debugging gives. Root is neither needed nor accepted. */
internal const val SHELL_UID = 2000

/**
 * Android debugging is only ever reached on this phone itself: the loopback address first, then the phone's own
 * network addresses. Never at an address found on the network.
 */
private const val LOCAL = "127.0.0.1"
private const val TAG = "PhoneUseAdb"
private val EXIT_LINE = Regex("\\[exit (\\d+)]\\s*$")
private const val HELPER_LOG = "/data/local/tmp/phoneuse_helper.log"

/**
 * Phone Use's own connection to this phone's Wireless debugging. It is used for pairing, starting
 * [DisplayService], [shell], which runs one fixed command built by [AdbCommands], and [exec], which runs a
 * command the owner approved and exists only while they keep free shell commands on. Whenever Wireless
 * debugging is on, [keep] holds one connection for [shell] and the helper; [exec] always has its own, so that cancelling
 * it cannot cut anything else. Except [shell] and [exec], public functions are for the main thread.
 */
object AdbLink {
    const val MIN_SDK = 31

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var service: IDisplayService? = null
    private val waiting = mutableListOf<(IDisplayService?) -> Unit>()

    /** The exact step the last attempt stopped at, for the Test connection button. */
    @Volatile var detail: String = ""
        private set

    enum class ReachState { UNKNOWN, CHECKING, YES, NO }

    /** Whether the last probe could reach Android's Wireless debugging, and what it found. */
    @Volatile var reach: ReachState = ReachState.UNKNOWN
        private set
    @Volatile var reachText: String = ""
        private set

    /** The Wireless debugging switch in Developer options: true, false, or null when this phone does not say. */
    fun wirelessSwitch(context: Context): Boolean? = runCatching {
        Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", -1).let { if (it < 0) null else it == 1 }
    }.getOrNull()

    /** Looks for Wireless debugging and connects once, closing at once, to learn whether it can be reached. Safe to call often. */
    fun probe(context: Context, done: () -> Unit = {}) {
        if (reach == ReachState.CHECKING) return
        val app = context.applicationContext
        reach = ReachState.CHECKING
        worker.execute {
            try {
                if (!paired(app)) { reachText = "Not paired yet."; reach = ReachState.NO }
                else {
                    val c = open(app)
                    if (c == null) { reachText = "Cannot reach it. ($detail)"; reach = ReachState.NO }
                    else { if (c.second) runCatching { c.first.disconnect() }; reachText = "Reachable."; reach = ReachState.YES }
                }
            } catch (e: AdbPairingRequiredException) {
                prefs(app).edit().putBoolean("paired", false).apply(); reachText = LinkProblem.NOT_PAIRED.message; reach = ReachState.NO
            } catch (e: AdbAuthenticationFailedException) {
                prefs(app).edit().putBoolean("paired", false).apply(); reachText = LinkProblem.NOT_PAIRED.message; reach = ReachState.NO
            } catch (e: Exception) { reachText = "Failed: ${e.javaClass.simpleName}"; reach = ReachState.NO }
            main.post { done() }
        }
    }

    /** Why the last attempt failed. */
    var problem: LinkProblem? = null
        private set

    private class Expected(val token: String) {
        val arrived = CountDownLatch(1)
        /** Dies with this process, which tells the helper to exit. */
        val lifeline = Binder()
    }

    @Volatile private var expected: Expected? = null

    private fun prefs(context: Context) = context.getSharedPreferences("adb_link", Context.MODE_PRIVATE)

    fun paired(context: Context) = prefs(context).getBoolean("paired", false)

    fun connected() = service?.asBinder()?.pingBinder() == true

    fun developerOptions(context: Context) =
        Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

    /** The phone's own IPv4 addresses on its networks, Wi-Fi first. */
    fun ownAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedByDescending { it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())

    /** The port Android debugging announces on this phone; null when it is not on. */
    private fun discover(context: Context, type: String, timeoutMs: Long): Int? {
        val port = AtomicInteger(-1)
        val found = CountDownLatch(1)
        val search = AdbMdns(context, type) { _, value ->
            if (value > 0) { port.set(value); found.countDown() }
        }
        search.start()
        try { found.await(timeoutMs, TimeUnit.MILLISECONDS) } finally { search.stop() }
        return port.get().takeIf { it > 0 }
    }

    /* The connection kept while Wireless debugging is on, for as long as this process lives. */

    private val connectLock = Any()
    /** The kept connection. It is only replaced under [connectLock]. */
    @Volatile private var held: AdbIdentity? = null
    @Volatile private var keeping = false
    private val linkThread: ScheduledExecutorService by lazy { Executors.newSingleThreadScheduledExecutor() }
    /** Only touched on [linkThread]. */
    private var keeper: LinkKeeper? = null

    @Volatile var linkState: LinkState = LinkState.DISABLED
        private set
    @Volatile var linkDetail: String = ""
        private set

    /** The state of the kept connection, for the AI and the settings screen. */
    fun linkText(): String = if (!keeping) "Needs Android 11 or later."
        else "${linkState.name}${if (linkDetail.isEmpty()) "" else ": $linkDetail"}"

    private fun onLink(work: (LinkKeeper) -> Unit) {
        linkThread.execute { keeper?.let { runCatching { work(it) }.onFailure { e -> Log.w(TAG, "link: ${e.javaClass.simpleName}") } } }
    }

    /** Something the connection depends on changed. */
    fun changed() = onLink { it.refresh() }

    /** Starts keeping a connection and watching for what affects it. */
    fun keep(context: Context) {
        if (Build.VERSION.SDK_INT < 30 || keeping) return
        keeping = true
        val app = context.applicationContext
        linkThread.execute { keeper = LinkKeeper(PhoneHost(app)).also { it.start() } }

        val observer = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) = changed()
        }
        runCatching { app.contentResolver.registerContentObserver(Settings.Global.getUriFor("adb_wifi_enabled"), false, observer) }
        val networks = app.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = changed()
            override fun onLost(network: Network) = changed()
        }
        val wifi = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        runCatching { networks.registerNetworkCallback(wifi, callback) }
    }

    /** Connections a command is using right now. */
    private val busy: MutableSet<AdbIdentity> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Goes up each time the owner takes access away, so that work that began before it does not carry on. */
    @Volatile private var revocations = 0

    private fun checkAllowed(since: Int) {
        if (since != revocations) throw ToolException("adb_unavailable", "The owner switched Wireless debugging off for the AI.")
    }

    /** Stops the commands that are running. An idle connection is kept. */
    fun revoke() {
        revocations++
        val running = busy.toList()
        // Closing blocks on a busy connection, so it is not done on the caller's thread.
        Thread { running.forEach { runCatching { it.disconnect() } }; changed() }.start()
    }

    private fun drop() {
        val old = synchronized(connectLock) { held.also { held = null } }
        runCatching { old?.disconnect() }
    }

    private class PhoneHost(private val app: Context) : LinkKeeper.Host {
        private var search: AdbMdns? = null

        override fun hasKey() = AdbIdentity.exists(app)
        @Suppress("DEPRECATION")
        override fun wifi(): Boolean = app.getSystemService(ConnectivityManager::class.java).let { manager ->
            manager.allNetworks.any { manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
        }
        override fun wireless() = wirelessSwitch(app)
        override fun healthy() = held?.let { runCatching { it.isConnected }.getOrDefault(false) } == true
        override fun connect(announced: Int?, search: Boolean): Attempt = connectQuietly(app, announced, search)
        override fun disconnect() = drop()

        override fun discovery(on: Boolean) {
            runCatching { search?.stop() }
            search = null
            if (!on) return
            runCatching {
                search = AdbMdns(app, AdbMdns.SERVICE_TYPE_TLS_CONNECT) { _, port ->
                    onLink { it.announced(port.takeIf { p -> p > 0 }) }
                }.also { it.start() }
            }.onFailure { Log.w(TAG, "discovery did not start: ${it.javaClass.simpleName}") }
        }

        override fun later(millis: Long, work: () -> Unit): () -> Unit {
            val task = linkThread.schedule({ runCatching(work) }, millis, TimeUnit.MILLISECONDS)
            return { task.cancel(false) }
        }

        override fun changed(state: LinkState, detail: String) {
            val before = linkState
            linkState = state
            linkDetail = detail
            if (state != before) (app as App).config.log("Wireless debugging: ${state.name.lowercase().replace('_', ' ')}")
        }
    }

    /**
     * One background attempt on the ports Android tells us about or that worked before. With [search] it then looks
     * through this phone's ports, as a command would, for phones that announce nothing.
     */
    private fun connectQuietly(context: Context, announced: Int?, search: Boolean): Attempt {
        return synchronized(connectLock) {
            if (held?.isConnected == true) return Attempt.Connected
            detail = ""
            val property = propertyPort()
            val saved = prefs(context).getInt("port", -1).takeIf { it > 0 }
            val ports = listOfNotNull(announced, property, saved).distinct()
            var why = "Android is not announcing the port."
            for (host in listOf(LOCAL) + ownAddresses()) for (port in ports) {
                try {
                    val (adb, failure) = attempt(context, port, host)
                    if (adb != null) return keepOpen(context, adb)
                    why = failure
                } catch (e: Exception) {
                    val refused = e is AdbPairingRequiredException || e is AdbAuthenticationFailedException
                    // A remembered port may belong to something else by now, so only Android's own answer counts.
                    if (refused && (port == announced || port == property)) {
                        prefs(context).edit().putBoolean("paired", false).apply()
                        return Attempt.Rejected(LinkProblem.NOT_PAIRED.message)
                    }
                    why = "port $port: ${e.javaClass.simpleName}"
                }
            }
            if (search) {
                try {
                    connectAny(context)?.let { return keepOpen(context, it.first) }
                } catch (e: Exception) {
                    noteRefusal(e)
                    why = "search: ${e.javaClass.simpleName}"
                }
                if (refusedInSearch) {
                    prefs(context).edit().putBoolean("paired", false).apply()
                    return Attempt.Rejected(LinkProblem.NOT_PAIRED.message)
                }
            }
            Attempt.Failed(why)
        }
    }

    /** A connection Android accepted also proves the pairing, whatever was recorded before. */
    private fun keepOpen(context: Context, adb: AdbIdentity): Attempt {
        held = adb
        prefs(context).edit().putBoolean("paired", true).apply()
        return Attempt.Connected
    }

    private fun unpair(context: Context) {
        prefs(context).edit().putBoolean("paired", false).apply()
        onLink { it.rejected() }
    }

    /** The kept connection, or a new one. The flag says the caller owns it and must close it. */
    private fun open(context: Context): Pair<AdbIdentity, Boolean>? {
        return synchronized(connectLock) {
        held?.takeIf { it.isConnected }?.let { return it to false }
        val adb = connectAny(context)?.first ?: return null
        if (!keeping) return adb to true
        runCatching { held?.disconnect() }
        held = adb
        changed()
        adb to false
        }
    }

    fun pair(context: Context, code: String, knownPort: Int?, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        problem = null
        worker.execute {
            val paired = pairOnAny(app, code, knownPort)
            main.post {
                if (paired) { prefs(app).edit().putBoolean("paired", true).apply(); changed() } else problem = LinkProblem.PAIRING_FAILED
                done(paired)
            }
        }
    }

    /**
     * Pairs on the port the notification saw or Android announces; when there is none, or it fails, tries the other
     * open ports of this phone, at its loopback address and then its own network addresses.
     */
    private fun pairOnAny(context: Context, code: String, knownPort: Int?): Boolean {
        val identity = AdbIdentity.loadForPairing(context)
        fun at(host: String, port: Int) = runCatching { identity.pair(host, port, code) }
            .onFailure { Log.w(TAG, "pairing failed on a port: ${it.javaClass.simpleName}") }.getOrDefault(false)
        val announced = knownPort ?: runCatching { discover(context, AdbMdns.SERVICE_TYPE_TLS_PAIRING, 8_000) }.getOrNull()
        val hosts = listOf(LOCAL) + ownAddresses()
        if (announced != null && hosts.any { at(it, announced) }) return true
        return hosts.any { host -> (openPorts(host) - listOfNotNull(announced).toSet()).any { at(host, it) } }
    }

    /** Hands over the helper, starting it first if needed; null when it cannot be had. */
    fun connect(context: Context, done: (IDisplayService?) -> Unit) {
        service?.takeIf { it.asBinder().pingBinder() }?.let { return done(it) }
        if (!paired(context)) return done(null)
        waiting += done
        if (waiting.size > 1) return
        problem = null
        val app = context.applicationContext
        worker.execute {
            val failure = startHelper(app)
            main.post {
                if (failure != null) {
                    problem = failure
                    if (failure == LinkProblem.NOT_PAIRED) prefs(app).edit().putBoolean("paired", false).apply()
                }
                val ready = waiting.toList()
                waiting.clear()
                val helper = service?.takeIf { it.asBinder().pingBinder() }
                ready.forEach { it(helper) }
            }
        }
    }

    /** The port Android reports in a system property, when this phone lets apps read it. */
    private fun propertyPort(): Int? = runCatching {
        val p = ProcessBuilder("/system/bin/getprop", "service.adb.tls.port").redirectErrorStream(true).start()
        p.inputStream.bufferedReader().use { it.readText() }.trim().toIntOrNull()?.takeIf { it in 1025..65535 }
    }.getOrNull()

    /** Every port worth trying, best first: what Android announces now, what it reports, what worked last time. */
    private fun candidatePorts(context: Context): List<Int> {
        val announced = runCatching { discover(context, AdbMdns.SERVICE_TYPE_TLS_CONNECT, 8_000) }.getOrNull()
        val property = propertyPort()
        val saved = prefs(context).getInt("port", -1).takeIf { it > 0 }
        detail = "mDNS: ${announced ?: "no answer"}, property: ${property ?: "unreadable"}, last good: ${saved ?: "none"}"
        return listOfNotNull(announced, property, saved).distinct()
    }

    /**
     * Ports something is listening on, on this phone itself, in the range Android picks the debugging port from.
     * For phones that do not announce the port. Refused connections return at once, so this takes a few seconds at most.
     */
    internal fun openPorts(host: String = LOCAL): List<Int> {
        val found = mutableListOf<Int>()
        val address = InetAddress.getByName(host)
        for (port in 30_000..65_535) {
            if (found.size >= 8) break
            runCatching { Socket().use { it.connect(InetSocketAddress(address, port), 100); found += port } }
        }
        return found
    }

    private fun attempt(context: Context, port: Int, host: String = LOCAL): Pair<AdbIdentity?, String> {
        val adb = AdbIdentity.load(context)
        val failure = try {
            if (adb.connect(host, port)) {
                prefs(context).edit().putInt("port", port).apply()
                detail += "; connected on $port"
                return adb to ""
            }
            "port $port refused the connection"
        } catch (e: AdbPairingRequiredException) {
            throw e
        } catch (e: AdbAuthenticationFailedException) {
            throw e
        } catch (e: Exception) {
            "port $port: ${e.javaClass.simpleName} ${e.message.orEmpty().take(80)}".trim()
        }
        runCatching { adb.disconnect() }
        return null to failure
    }

    /** Connects to the first port that answers. Returns the connected identity and port, or sets a problem. */
    /** The last search met a port where Android refused the key. */
    @Volatile private var refusedInSearch = false

    private fun noteRefusal(e: Throwable) {
        if (e is AdbPairingRequiredException || e is AdbAuthenticationFailedException) refusedInSearch = true
    }

    private fun connectAny(context: Context): Pair<AdbIdentity, Int>? {
        return synchronized(connectLock) {
        problem = null
        refusedInSearch = false
        // While a connection is held, its port is known to be good, so nothing needs to be looked up.
        val known = prefs(context).getInt("port", -1)
        if (held?.isConnected == true && known > 0) attempt(context, known).first?.let { return it to known }
        val ports = candidatePorts(context)
        var lastFailure = ""
        for (port in ports) {
            repeat(2) { round ->
                val (adb, failure) = attempt(context, port)
                if (adb != null) return adb to port
                lastFailure = failure
                if (round == 0) Thread.sleep(800)
            }
        }
        // The port changes every time Wireless debugging is switched on, so a remembered one is often stale.
        val others = openPorts() - ports.toSet()
        detail += "; searched this phone: ${others.size} other open port(s)"
        for (port in others) {
            val (adb, failure) = runCatching { attempt(context, port) }.getOrElse { noteRefusal(it); null to "port $port: ${it.javaClass.simpleName}" }
            if (adb != null) return adb to port
            lastFailure = failure
        }
        // Last resort: the same ports at the phone's own network address, for phones that refuse the loopback one.
        for (host in ownAddresses()) {
            for (port in (ports + openPorts(host)).distinct()) {
                val (adb, failure) = runCatching { attempt(context, port, host) }.getOrElse { noteRefusal(it); null to "port $port: ${it.javaClass.simpleName}" }
                if (adb != null) return adb to port
                lastFailure = failure
            }
        }
        if (ports.isEmpty() && others.isEmpty()) problem = LinkProblem.NO_WIRELESS_DEBUGGING
        else detail += "; $lastFailure"
        return null
        }
    }

    /** Checks the whole path (find the port, connect) without starting the helper. */
    fun test(context: Context, done: (String) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            val text = try {
                if (!paired(app)) "Not paired yet."
                else {
                    val c = open(app)
                    if (c == null) "Could not connect. ${problem?.message ?: "Wireless debugging is on but refused the connection."} ($detail)"
                    else {
                        if (c.second) runCatching { c.first.disconnect() }
                        "Connected to Wireless debugging on port ${prefs(app).getInt("port", -1)}. ($detail)"
                    }
                }
            } catch (e: AdbPairingRequiredException) {
                prefs(app).edit().putBoolean("paired", false).apply(); "${LinkProblem.NOT_PAIRED.message} ($detail)"
            } catch (e: AdbAuthenticationFailedException) {
                prefs(app).edit().putBoolean("paired", false).apply(); "${LinkProblem.NOT_PAIRED.message} ($detail)"
            } catch (e: Exception) { "Failed: ${e.javaClass.simpleName} ($detail)" }
            main.post { done(text) }
        }
    }

    private fun startHelper(context: Context): LinkProblem? {
        var own: AdbIdentity? = null
        try {
            val (adb, owned) = open(context) ?: return problem ?: LinkProblem.HELPER_FAILED
            if (owned) own = adb
            val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            val expecting = Expected(token)
            expected = expecting
            val command = serverCommand(context.applicationInfo.sourceDir, context.packageName, token, Process.myUid() / 100_000)
            adb.openStream("shell:$command").use { stream ->
                val reply = StringBuilder()
                val buffer = ByteArray(256)
                val input = stream.openInputStream()
                runCatching {
                    while (!reply.contains("started")) {
                        val count = input.read(buffer, 0, buffer.size)
                        if (count < 0) break
                        reply.append(String(buffer, 0, count))
                    }
                }
            }
            if (expecting.arrived.await(20, TimeUnit.SECONDS)) return null
            detail += "; helper said: ${helperLog(adb)}"
            drop()
            return LinkProblem.HELPER_FAILED
        } catch (e: AdbPairingRequiredException) {
            return LinkProblem.NOT_PAIRED
        } catch (e: AdbAuthenticationFailedException) {
            return LinkProblem.NOT_PAIRED
        } catch (e: Exception) {
            Log.w(TAG, "could not start the helper: ${e.javaClass.simpleName}")
            drop()
            detail += "; ${e.javaClass.simpleName} ${e.message.orEmpty().take(80)}"
            return LinkProblem.HELPER_FAILED
        } finally {
            expected = null
            runCatching { own?.disconnect() }
        }
    }

    /** The end of what the helper printed, to say why it did not come back. */
    private fun helperLog(adb: AdbIdentity): String = runCatching {
        adb.openStream("shell:grep -v '^[[:space:]]*at ' $HELPER_LOG | tail -n 4").use { stream ->
            val out = StringBuilder()
            val reader = Thread {
                runCatching {
                    val input = stream.openInputStream()
                    val buffer = ByteArray(1024)
                    while (out.length < 600) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        synchronized(out) { out.append(String(buffer, 0, n)) }
                    }
                }
            }.apply { isDaemon = true; start() }
            reader.join(3_000)
            synchronized(out) { out.toString() }.trim().replace('\n', ' ').take(600).ifEmpty { "nothing" }
        }
    }.getOrDefault("unreadable")

    private val shellLock = Any()

    /**
     * Runs one command that [AdbCommands] built (never text from a model) as the shell user and returns its
     * output. Call off the main thread. Throws [ToolException] with a message fit to show when it cannot.
     */
    fun shell(context: Context, command: String, what: AdbCommands.Read? = null): String {
        val since = revocations
        return synchronized(shellLock) { locked(context, command, what, since) }
    }

    private fun locked(context: Context, command: String, what: AdbCommands.Read?, since: Int): String {
        checkAllowed(since)
        check(Looper.myLooper() != Looper.getMainLooper()) { "shell() blocks and must not run on the main thread" }
        val app = context.applicationContext
        if (!paired(app)) throw ToolException("adb_not_paired", "Phone Use is not paired with Wireless debugging. The owner pairs it in Settings, Wireless debugging.")
        var connection = try {
            open(app)
        } catch (e: AdbPairingRequiredException) {
            unpair(app)
            throw ToolException("adb_not_paired", LinkProblem.NOT_PAIRED.message)
        } catch (e: AdbAuthenticationFailedException) {
            unpair(app)
            throw ToolException("adb_not_paired", LinkProblem.NOT_PAIRED.message)
        } ?: throw ToolException("adb_unreachable", "Could not connect to Wireless debugging. ${problem?.message ?: ""} ($detail)".replace("  ", " "))
        try {
            busy += connection.first
            checkAllowed(since)
            val line = "shell:$command; echo \"[exit \$?]\""
            val stream = try {
                connection.first.openStream(line)
            } catch (e: java.io.IOException) {
                // The command may already have reached the phone, so only one that changes nothing is sent again.
                val kept = !connection.second
                drop()
                busy -= connection.first
                checkAllowed(since)
                if (!kept) throw e
                if (what == null) throw ToolException("adb_uncertain",
                    "The connection was lost while the command was being sent. It may or may not have run: check before trying again.")
                connection = open(app) ?: throw ToolException("adb_unreachable", "Could not connect to Wireless debugging. ($detail)")
                busy += connection.first
                checkAllowed(since)
                connection.first.openStream(line)
            }
            val out = StringBuilder()
            val reader = Thread {
                runCatching {
                    val input = stream.openInputStream()
                    val buffer = ByteArray(4096)
                    while (out.length < 200_000) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        synchronized(out) { out.append(String(buffer, 0, n)) }
                        // The exit line is the end; the stream does not always report that it was closed.
                        if (EXIT_LINE.containsMatchIn(synchronized(out) { out.takeLast(20).toString() })) break
                    }
                }
            }.apply { isDaemon = true; start() }
            try {
                reader.join(25_000)
            } catch (e: InterruptedException) {
                runCatching { stream.close() }
                throw e
            }
            if (reader.isAlive) {
                runCatching { stream.close() }
                drop()
                throw ToolException("timeout", "The command did not finish within 25 seconds and was stopped.")
            }
            runCatching { stream.close() }
            val text = synchronized(out) { out.toString() }
            checkAllowed(since)
            val code = EXIT_LINE.find(text)
            val body = text.replace(EXIT_LINE, "").trim()
            if (code == null) {
                drop()
                throw ToolException("adb_failed", "The shell gave no exit status. Output: ${body.take(500)}")
            }
            if (code.groupValues[1] != "0") {
                val (kind, message) = AdbCommands.failure(what, code.groupValues[1].toIntOrNull() ?: -1, body)
                throw ToolException(kind, message)
            }
            return body.ifEmpty { "Done." }
        } catch (e: AdbPairingRequiredException) {
            prefs(app).edit().putBoolean("paired", false).apply()
            throw ToolException("adb_not_paired", LinkProblem.NOT_PAIRED.message)
        } catch (e: AdbAuthenticationFailedException) {
            prefs(app).edit().putBoolean("paired", false).apply()
            throw ToolException("adb_not_paired", LinkProblem.NOT_PAIRED.message)
        } catch (e: java.io.IOException) {
            throw ToolException("adb_unreachable", "The connection to Wireless debugging was lost.")
        } finally {
            busy -= connection.first
            if (connection.second) runCatching { connection.first.disconnect() }
        }
    }

    /**
     * Runs [command], which the owner approved, over its own connection with ADB's shell protocol, so that
     * stdout, stderr and the exit code arrive separately. Returns null when no exit code arrived.
     * [onCancel] receives the action that stops it. Android's own `timeout` is a second limit on the phone.
     */
    fun exec(
        context: Context, command: String, seconds: Int, out: (ByteArray) -> Unit, err: (ByteArray) -> Unit,
        onCancel: (() -> Unit) -> Unit
    ): Int? {
        check(Looper.myLooper() != Looper.getMainLooper()) { "exec() blocks and must not run on the main thread" }
        val app = context.applicationContext
        if (!paired(app)) throw ToolException("adb_not_paired", "Phone Use is not paired with Wireless debugging. The owner pairs it in Settings, Wireless debugging.")
        fun unpaired(): Nothing {
            unpair(app)
            throw ToolException("adb_not_paired", LinkProblem.NOT_PAIRED.message)
        }
        val since = revocations
        val identity = synchronized(shellLock) {
            try {
                connectAny(app)?.first
            } catch (e: AdbPairingRequiredException) {
                unpaired()
            } catch (e: AdbAuthenticationFailedException) {
                unpaired()
            }
        } ?: throw ToolException("adb_unreachable", "Could not connect to Wireless debugging. It may be off after a restart or a Wi-Fi change. ($detail)")
        try {
            busy += identity
            checkAllowed(since)
            val quoted = "'" + command.replace("'", "'\\''") + "'"
            val stream = identity.openStream("shell,v2,raw:timeout -s 9 ${seconds + 3} sh -c $quoted")
            onCancel {
                // Closing blocks on a busy connection, so it is not done on the caller's thread.
                Thread { runCatching { stream.close() }; runCatching { identity.disconnect() } }.start()
            }
            return ShellProtocol.read(stream.openInputStream(), out, err).also { checkAllowed(since) }
        } finally {
            busy -= identity
            runCatching { identity.disconnect() }
        }
    }

    /**
     * The command that starts Phone Use's own helper from its own APK. Nothing a person, a page or a model
     * writes can reach it, and odd characters are refused.
     */
    internal fun serverCommand(apk: String, packageName: String, token: String, userId: Int): String {
        require(apk.startsWith("/") && apk.endsWith(".apk") && apk.all { it.isLetterOrDigit() || it in "/._-=~+" }) { "Unexpected APK path" }
        require(packageName.all { it.isLetterOrDigit() || it in "._" })
        require(token.length == 32 && token.all { it in '0'..'9' || it in 'a'..'f' })
        require(userId >= 0)
        return "CLASSPATH='$apk' setsid /system/bin/app_process /system/bin --nice-name=phoneuse_display " +
            "${ServerMain::class.java.name} $token $userId $packageName </dev/null >$HELPER_LOG 2>&1 & sleep 2; echo started"
    }

    /** Called on a binder thread once the helper runs. Accepted only from shell, with the one-time token. */
    internal fun serverArrived(token: String, helper: IBinder, callerUid: Int): IBinder? {
        val expecting = expected ?: return null
        if (callerUid != SHELL_UID) return null
        if (!MessageDigest.isEqual(token.toByteArray(), expecting.token.toByteArray())) return null
        expected = null
        val connected = IDisplayService.Stub.asInterface(helper)
        // Set here rather than posted, so it is ready before the waiting thread is released.
        main.post {
            service = connected
            runCatching { helper.linkToDeath({ main.post { if (service === connected) service = null } }, 0) }
        }
        expecting.arrived.countDown()
        return expecting.lifeline
    }

    /**
     * The command that would start the helper, with its one-time token armed. The emulator test runs it as
     * shell in place of a paired connection; only the debug build's test receiver calls this.
     */
    internal fun expectHelper(context: Context): String {
        val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        expected = Expected(token)
        return serverCommand(context.applicationInfo.sourceDir, context.packageName, token, Process.myUid() / 100_000)
    }

    /** Stops the helper and deletes the pairing key. Android's list of paired devices is not changed. */
    fun forget(context: Context) {
        val helper = service
        val app = context.applicationContext
        service = null
        prefs(app).edit().clear().apply()
        worker.execute {
            runCatching { helper?.destroy() }
            AdbIdentity.delete(app)
            drop()
            changed()
        }
        problem = null
    }
}
