package dev.carlospeter.phoneuse

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Keeps a free Cloudflare Quick Tunnel to the local server running, using the bundled cloudflared. The
 * address is new every time the process starts, so the process is only restarted when it has exited or
 * never connected. cloudflared handles network changes itself and keeps its address while it runs.
 */
class Tunnel(
    private val context: Context,
    private val port: Int,
    private val log: (String) -> Unit,
    /** Null while there is no address. */
    private val onUrl: (String?) -> Unit,
    private val onError: (String) -> Unit
) {
    @Volatile private var stopped = false
    @Volatile private var process: Process? = null
    private var worker: Thread? = null

    private val binary = File(context.applicationInfo.nativeLibraryDir, "libcloudflared.so")

    fun start() {
        worker = thread(name = "phoneuse-tunnel", isDaemon = true) {
            var wait = 5_000L
            var protocol = "quic"
            while (!stopped) {
                if (!binary.canExecute()) {
                    onError("This build has no tunnel engine for this processor")
                    return@thread
                }
                val connected = try {
                    run(protocol)
                } catch (e: Exception) {
                    log("Tunnel error: ${e.message}")
                    false
                }
                onUrl(null)
                if (stopped) break
                // Some networks drop UDP, so after a failed start the other protocol is used.
                if (!connected) protocol = if (protocol == "quic") "http2" else "quic" else wait = 5_000L
                onError("Tunnel is down; retrying in ${wait / 1000} s")
                try { Thread.sleep(wait) } catch (e: InterruptedException) { break }
                wait = (wait * 2).coerceAtMost(120_000)
            }
        }
    }

    /** Runs cloudflared until it exits. True if it got as far as a working connection. */
    private fun run(protocol: String): Boolean {
        val builder = ProcessBuilder(
            binary.path, "tunnel", "--no-autoupdate", "--protocol", protocol, "--url", "http://127.0.0.1:$port"
        ).redirectErrorStream(true)
        builder.environment()["HOME"] = context.filesDir.path
        builder.environment()["TMPDIR"] = context.cacheDir.path
        val p = builder.start()
        process = p
        if (stopped) p.destroy()
        log("Tunnel starting ($protocol)")
        var url: String? = null
        var connected = false
        val watchdog = thread(isDaemon = true) {
            try {
                Thread.sleep(45_000)
                if (!connected) {
                    log("No tunnel connection after 45 s")
                    p.destroy()
                }
            } catch (_: InterruptedException) {
            }
        }
        p.inputStream.bufferedReader().forEachLine { line ->
            android.util.Log.d("PhoneUseTunnel", line)
            if (url == null) {
                url = address.find(line)?.value
            }
            if (!connected && url != null && "Registered tunnel connection" in line) {
                connected = true
                log("Tunnel connected ($protocol)")
                onUrl(url)
            }
            if (" ERR " in line) log("cloudflared: ${line.substringAfter(" ERR ").take(150)}")
        }
        watchdog.interrupt()
        log("Tunnel process exited (${runCatching { p.waitFor() }.getOrDefault(-1)})")
        return connected
    }

    fun stop() {
        stopped = true
        process?.destroy()
        worker?.interrupt()
    }

    companion object {
        private val address = Regex("https://(?!api\\.)[a-z0-9-]+\\.trycloudflare\\.com")

        /** True when the public address answers. Call from a background thread. */
        fun reachable(url: String): Boolean = runCatching {
            val c = URL("$url/health").openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            try { c.responseCode == 200 } finally { c.disconnect() }
        }.getOrDefault(false)
    }
}
