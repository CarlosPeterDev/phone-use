package dev.carlospeter.phoneuse.adb

import android.content.Context
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.util.Log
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
 * command the owner approved and exists only while they keep free shell commands on. Each connection is
 * closed as soon as it has answered. Except [shell] and [exec], public functions are for the main thread.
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
    fun wirelessSwitch(context: Context): Boolean? =
        Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", -1).let { if (it < 0) null else it == 1 }

    /** Looks for Wireless debugging and connects once, closing at once, to learn whether it can be reached. Safe to call often. */
    fun probe(context: Context, done: () -> Unit = {}) {
        if (reach == ReachState.CHECKING) return
        val app = context.applicationContext
        reach = ReachState.CHECKING
        worker.execute {
            try {
                if (!paired(app)) { reachText = "Not paired yet."; reach = ReachState.NO }
                else {
                    val c = connectAny(app)
                    if (c == null) { reachText = "Cannot reach it. ($detail)"; reach = ReachState.NO }
                    else { runCatching { c.first.disconnect() }; reachText = "Reachable on port ${c.second}."; reach = ReachState.YES }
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

    fun pair(context: Context, code: String, knownPort: Int?, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        problem = null
        worker.execute {
            val paired = pairOnAny(app, code, knownPort)
            main.post {
                if (paired) prefs(app).edit().putBoolean("paired", true).apply() else problem = LinkProblem.PAIRING_FAILED
                done(paired)
            }
        }
    }

    /**
     * Pairs on the port the notification saw or Android announces; when there is none, or it fails, tries the other
     * open ports of this phone, at its loopback address and then its own network addresses.
     */
    private fun pairOnAny(context: Context, code: String, knownPort: Int?): Boolean {
        val identity = AdbIdentity.load(context)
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
    private fun connectAny(context: Context): Pair<AdbIdentity, Int>? {
        problem = null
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
            val (adb, failure) = runCatching { attempt(context, port) }.getOrElse { null to "port $port: ${it.javaClass.simpleName}" }
            if (adb != null) return adb to port
            lastFailure = failure
        }
        // Last resort: the same ports at the phone's own network address, for phones that refuse the loopback one.
        for (host in ownAddresses()) {
            for (port in (ports + openPorts(host)).distinct()) {
                val (adb, failure) = runCatching { attempt(context, port, host) }.getOrElse { null to "port $port: ${it.javaClass.simpleName}" }
                if (adb != null) return adb to port
                lastFailure = failure
            }
        }
        if (ports.isEmpty() && others.isEmpty()) problem = LinkProblem.NO_WIRELESS_DEBUGGING
        else detail += "; $lastFailure"
        return null
    }

    /** Checks the whole path (find the port, connect) without starting the helper. */
    fun test(context: Context, done: (String) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            val text = try {
                if (!paired(app)) "Not paired yet."
                else {
                    val c = connectAny(app)
                    if (c == null) "Could not connect. ${problem?.message ?: "Wireless debugging is on but refused the connection."} ($detail)"
                    else { runCatching { c.first.disconnect() }; "Connected to Wireless debugging on port ${c.second}. ($detail)" }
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
        var identity: AdbIdentity? = null
        try {
            val (adb, _) = connectAny(context)?.also { identity = it.first } ?: return problem ?: LinkProblem.HELPER_FAILED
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
            return LinkProblem.HELPER_FAILED
        } catch (e: AdbPairingRequiredException) {
            return LinkProblem.NOT_PAIRED
        } catch (e: AdbAuthenticationFailedException) {
            return LinkProblem.NOT_PAIRED
        } catch (e: Exception) {
            Log.w(TAG, "could not start the helper: ${e.javaClass.simpleName}")
            detail += "; ${e.javaClass.simpleName} ${e.message.orEmpty().take(80)}"
            return LinkProblem.HELPER_FAILED
        } finally {
            expected = null
            runCatching { identity?.disconnect() }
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
    fun shell(context: Context, command: String): String = synchronized(shellLock) {
        check(Looper.myLooper() != Looper.getMainLooper()) { "shell() blocks and must not run on the main thread" }
        val app = context.applicationContext
        if (!paired(app)) throw ToolException("adb_not_paired", "Phone Use is not paired with Wireless debugging. The owner pairs it in Settings, Wireless debugging.")
        val identity = try {
            connectAny(app)?.first
        } catch (e: AdbPairingRequiredException) {
            prefs(app).edit().putBoolean("paired", false).apply()
            throw ToolException("adb_not_paired", LinkProblem.NOT_PAIRED.message)
        } catch (e: AdbAuthenticationFailedException) {
            prefs(app).edit().putBoolean("paired", false).apply()
            throw ToolException("adb_not_paired", LinkProblem.NOT_PAIRED.message)
        } ?: throw ToolException("adb_unreachable", "Could not connect to Wireless debugging. ${problem?.message ?: ""} ($detail)".replace("  ", " "))
        try {
            val stream = identity.openStream("shell:$command; echo \"[exit \$?]\"")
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
                throw ToolException("timeout", "The command did not finish within 25 seconds and was stopped.")
            }
            runCatching { stream.close() }
            val text = synchronized(out) { out.toString() }
            val code = EXIT_LINE.find(text)
            val body = text.replace(EXIT_LINE, "").trim()
            if (code == null) throw ToolException("adb_failed", "The shell gave no exit status. Output: ${body.take(500)}")
            if (code.groupValues[1] != "0") throw ToolException("adb_failed", "The command failed (exit ${code.groupValues[1]}). ${body.take(500)}".trim())
            body.ifEmpty { "Done." }
        } catch (e: AdbPairingRequiredException) {
            prefs(app).edit().putBoolean("paired", false).apply()
            throw ToolException("adb_not_paired", LinkProblem.NOT_PAIRED.message)
        } catch (e: AdbAuthenticationFailedException) {
            prefs(app).edit().putBoolean("paired", false).apply()
            throw ToolException("adb_not_paired", LinkProblem.NOT_PAIRED.message)
        } finally {
            runCatching { identity.disconnect() }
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
            prefs(app).edit().putBoolean("paired", false).apply()
            throw ToolException("adb_not_paired", LinkProblem.NOT_PAIRED.message)
        }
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
            val quoted = "'" + command.replace("'", "'\\''") + "'"
            val stream = identity.openStream("shell,v2,raw:timeout -s 9 ${seconds + 3} sh -c $quoted")
            onCancel {
                // Closing blocks on a busy connection, so it is not done on the caller's thread.
                Thread { runCatching { stream.close() }; runCatching { identity.disconnect() } }.start()
            }
            return ShellProtocol.read(stream.openInputStream(), out, err)
        } finally {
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
        worker.execute {
            runCatching { helper?.destroy() }
            AdbIdentity.delete(app)
        }
        prefs(app).edit().clear().apply()
        problem = null
    }
}
