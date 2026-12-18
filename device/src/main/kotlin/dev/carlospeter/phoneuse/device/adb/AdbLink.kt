package dev.carlospeter.phoneuse.device.adb

import android.content.Context
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.util.Log
import dev.carlospeter.phoneuse.core.DeviceException
import io.github.muntashirakon.adb.AdbAuthenticationFailedException
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.android.AdbMdns
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

enum class LinkProblem(val message: String) {
    NO_WIRELESS_DEBUGGING("Wireless debugging is off."),
    NOT_PAIRED("This phone no longer trusts PhoneUse. Pair again."),
    PAIRING_FAILED("Pairing failed. Check the code."),
    HELPER_FAILED("The helper did not start on this phone.")
}

/** The shell identity Android debugging gives. Root is neither needed nor accepted. */
internal const val SHELL_UID = 2000

/** Android debugging is only ever reached on this phone itself, never at an address found on the network. */
private const val LOCAL = "127.0.0.1"
private const val TAG = "PhoneUseAdb"

/**
 * PhoneUse's own connection to this phone's Wireless debugging. It is used for three things only: pairing,
 * starting [DisplayService], and [shell], which runs one fixed command built by [AdbCommands]. Each connection
 * is closed as soon as it has answered. Except [shell], public functions are for the main thread.
 */
object AdbLink {
    const val MIN_SDK = 31

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var service: IDisplayService? = null
    private val waiting = mutableListOf<(IDisplayService?) -> Unit>()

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
            val paired = runCatching {
                val port = knownPort ?: discover(app, AdbMdns.SERVICE_TYPE_TLS_PAIRING, 8_000) ?: error("No pairing screen found")
                AdbIdentity.load(app).pair(LOCAL, port, code)
            }.onFailure { Log.w(TAG, "pairing failed: ${it.javaClass.simpleName}") }.getOrDefault(false)
            main.post {
                if (paired) prefs(app).edit().putBoolean("paired", true).apply() else problem = LinkProblem.PAIRING_FAILED
                done(paired)
            }
        }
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

    private fun startHelper(context: Context): LinkProblem? {
        val announced = runCatching { discover(context, AdbMdns.SERVICE_TYPE_TLS_CONNECT, 10_000) }.getOrNull()
        // Android does not always answer a second search, so the last port that worked is tried then.
        val port = announced ?: prefs(context).getInt("port", -1).takeIf { it > 0 } ?: return LinkProblem.NO_WIRELESS_DEBUGGING
        var identity: AdbIdentity? = null
        try {
            val adb = AdbIdentity.load(context).also { identity = it }
            if (!adb.connect(LOCAL, port)) return LinkProblem.HELPER_FAILED
            prefs(context).edit().putInt("port", port).apply()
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
            return if (expecting.arrived.await(20, TimeUnit.SECONDS)) null else LinkProblem.HELPER_FAILED
        } catch (e: AdbPairingRequiredException) {
            return LinkProblem.NOT_PAIRED
        } catch (e: AdbAuthenticationFailedException) {
            return LinkProblem.NOT_PAIRED
        } catch (e: Exception) {
            Log.w(TAG, "could not start the helper: ${e.javaClass.simpleName}")
            return if (announced == null) LinkProblem.NO_WIRELESS_DEBUGGING else LinkProblem.HELPER_FAILED
        } finally {
            expected = null
            runCatching { identity?.disconnect() }
        }
    }

    private val shellLock = Any()

    /**
     * Runs one command that [AdbCommands] built (never text from a model) as the shell user and returns its
     * output. Call off the main thread. Throws [DeviceException] with a message fit to show when it cannot.
     */
    fun shell(context: Context, command: String): String = synchronized(shellLock) {
        check(Looper.myLooper() != Looper.getMainLooper()) { "shell() blocks and must not run on the main thread" }
        val app = context.applicationContext
        if (!paired(app)) throw DeviceException("PhoneUse is not paired with Wireless debugging. Pair it under Display mode first.")
        val announced = runCatching { discover(app, AdbMdns.SERVICE_TYPE_TLS_CONNECT, 10_000) }.getOrNull()
        val port = announced ?: prefs(app).getInt("port", -1).takeIf { it > 0 } ?: throw DeviceException(LinkProblem.NO_WIRELESS_DEBUGGING.message)
        val identity = AdbIdentity.load(app)
        try {
            if (!identity.connect(LOCAL, port)) throw DeviceException("Could not connect to Wireless debugging.")
            prefs(app).edit().putInt("port", port).apply()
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
                throw DeviceException("The command did not finish within 25 seconds and was stopped.")
            }
            runCatching { stream.close() }
            val text = synchronized(out) { out.toString() }
            val code = Regex("\\[exit (\\d+)]\\s*$").find(text)
            val body = text.replace(Regex("\\[exit \\d+]\\s*$"), "").trim()
            if (code == null) throw DeviceException("The shell gave no exit status. Output: ${body.take(500)}")
            if (code.groupValues[1] != "0") throw DeviceException("The command failed (exit ${code.groupValues[1]}). ${body.take(500)}".trim())
            body.ifEmpty { "Done." }
        } catch (e: AdbPairingRequiredException) {
            prefs(app).edit().putBoolean("paired", false).apply()
            throw DeviceException(LinkProblem.NOT_PAIRED.message)
        } catch (e: AdbAuthenticationFailedException) {
            prefs(app).edit().putBoolean("paired", false).apply()
            throw DeviceException(LinkProblem.NOT_PAIRED.message)
        } finally {
            runCatching { identity.disconnect() }
        }
    }

    /**
     * The command that starts PhoneUse's own helper from its own APK. Nothing a person, a page or a model
     * writes can reach it, and odd characters are refused.
     */
    internal fun serverCommand(apk: String, packageName: String, token: String, userId: Int): String {
        require(apk.startsWith("/") && apk.endsWith(".apk") && apk.all { it.isLetterOrDigit() || it in "/._-=~+" }) { "Unexpected APK path" }
        require(packageName.all { it.isLetterOrDigit() || it in "._" })
        require(token.length == 32 && token.all { it in '0'..'9' || it in 'a'..'f' })
        require(userId >= 0)
        return "CLASSPATH='$apk' setsid /system/bin/app_process /system/bin --nice-name=phoneuse_display " +
            "${ServerMain::class.java.name} $token $userId $packageName </dev/null >/dev/null 2>&1 & sleep 2; echo started"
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
