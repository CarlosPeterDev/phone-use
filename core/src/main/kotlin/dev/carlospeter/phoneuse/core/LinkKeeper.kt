package dev.carlospeter.phoneuse.core

enum class LinkState {
    DISABLED, DISCOVERING, CONNECTING, CONNECTED, RETRY_WAIT, NETWORK_UNAVAILABLE, PERMISSION_REQUIRED, AUTHENTICATION_FAILED
}

/** What one attempt to connect came to. */
sealed class Attempt {
    object Connected : Attempt()
    data class Failed(val why: String) : Attempt()
    /** Android no longer trusts the key: only pairing again helps. */
    data class Rejected(val why: String) : Attempt()
}

/**
 * Decides when to connect to Wireless debugging, and when to leave it alone. It holds no Android types, so the
 * whole behaviour is tested on a computer. Every function must be called from one thread; [Host.connect] may block it.
 */
class LinkKeeper(private val host: Host) {
    interface Host {
        /** The owner lets the AI use Wireless debugging. */
        fun allowed(): Boolean
        fun paired(): Boolean
        fun wifi(): Boolean
        /** Android's switch, or null when this phone does not say. */
        fun wireless(): Boolean?
        /** A connection is held and still open. It must not send anything. */
        fun healthy(): Boolean
        /** Connects and keeps the connection. [announced] is the port Android advertises now. */
        fun connect(announced: Int?): Attempt
        fun disconnect()
        /** Starts listening for the advertised service, or stops. */
        fun discovery(on: Boolean)
        /** Runs [work] later on the keeper's thread. Returns what cancels it. */
        fun later(millis: Long, work: () -> Unit): () -> Unit
        fun changed(state: LinkState, detail: String)
    }

    var state = LinkState.DISABLED
        private set
    var detail = ""
        private set
    private var running = false
    private var announced: Int? = null
    private var failures = 0
    private var rejected = false
    private var listening = false
    private var cancel: (() -> Unit)? = null

    fun start() {
        if (running) return
        running = true
        reset()
        evaluate()
    }

    fun stop() {
        running = false
        unschedule()
        listen(false)
        host.disconnect()
        announced = null
        set(LinkState.DISABLED, "The session is not running.")
    }

    /** Something outside changed. [fresh] forgets earlier failures, because they say nothing about the new situation. */
    fun refresh(fresh: Boolean = true) {
        if (!running) return
        if (fresh) reset()
        evaluate()
    }

    /** Android turned the key down somewhere else, such as while running a command. */
    fun rejected() {
        rejected = true
        refresh()
    }

    /** The advertised port appeared, or null when the service went away. */
    fun announced(port: Int?) {
        if (!running) return
        val isNew = port != null && port != announced
        announced = port
        if (isNew) reset()
        // The same port announced again (discovery was restarted) must not cut a wait short.
        if (isNew || port == null) evaluate()
    }

    private fun reset() {
        failures = 0
        unschedule()
    }

    private fun unschedule() {
        cancel?.invoke()
        cancel = null
    }

    private fun set(next: LinkState, why: String) {
        if (next == state && why == detail) return
        state = next
        detail = why
        host.changed(next, why)
    }

    private fun listen(on: Boolean) {
        if (listening == on) return
        listening = on
        host.discovery(on)
    }

    /** Nothing to try until something outside changes, so no timer and no listening. */
    private fun rest(next: LinkState, why: String) {
        unschedule()
        listen(false)
        host.disconnect()
        // Whatever was advertised before is stale by the time there is something to try again.
        announced = null
        failures = 0
        set(next, why)
    }

    private fun evaluate() {
        if (!running) return
        if (!host.allowed()) return rest(LinkState.DISABLED, "Wireless debugging is not allowed for the AI.")
        if (!host.paired()) {
            return if (rejected) rest(LinkState.AUTHENTICATION_FAILED, "This phone no longer trusts Phone Use. Pair again.")
            else rest(LinkState.PERMISSION_REQUIRED, "Phone Use is not paired with Wireless debugging.")
        }
        rejected = false
        val switch = host.wireless()
        if (switch == false) {
            return if (!host.wifi()) rest(LinkState.NETWORK_UNAVAILABLE, "Wi-Fi is off. Wireless debugging needs it.")
            else rest(LinkState.DISABLED, "Wireless debugging is off in Developer options.")
        }
        if (host.healthy()) {
            failures = 0
            listen(false)
            unschedule()
            set(LinkState.CONNECTED, "")
            watch()
            return
        }
        if (switch == null && !host.wifi()) return rest(LinkState.NETWORK_UNAVAILABLE, "Wi-Fi is off. Wireless debugging needs it.")
        if (state == LinkState.CONNECTED) {
            host.disconnect()
            announced = null
            reset()
        }
        listen(true)
        if (cancel != null || failures >= MAX_FAILURES) return
        if (announced != null) return attempt()
        set(LinkState.DISCOVERING, "Looking for Wireless debugging.")
        cancel = host.later(DISCOVERY_MS) { cancel = null; attempt() }
    }

    private fun attempt() {
        if (!running || !host.allowed() || !host.paired() || host.wireless() == false || host.healthy()) return evaluate()
        unschedule()
        set(LinkState.CONNECTING, "Connecting.")
        when (val result = host.connect(announced)) {
            // A connection that closed at once is a failure, or this would go round without waiting.
            Attempt.Connected -> if (host.healthy()) evaluate() else failed("The connection closed at once.")
            is Attempt.Rejected -> {
                rejected = true
                rest(LinkState.AUTHENTICATION_FAILED, result.why)
            }
            is Attempt.Failed -> failed(result.why)
        }
    }

    private fun failed(why: String) {
        failures++
        if (failures >= MAX_FAILURES) {
            set(LinkState.RETRY_WAIT, "$why Waiting for Wi-Fi or Wireless debugging to change.")
            return
        }
        set(LinkState.RETRY_WAIT, why)
        cancel = host.later(delay(failures)) {
            cancel = null
            // A lookup that failed to resolve is never retried by Android, so listening starts again.
            listen(false)
            listen(true)
            attempt()
        }
    }

    /** Only asks the open socket whether it is still open. */
    private fun watch() {
        cancel = host.later(CHECK_MS) { cancel = null; evaluate() }
    }

    companion object {
        const val DISCOVERY_MS = 3_000L
        const val CHECK_MS = 60_000L
        const val MAX_FAILURES = 8
        fun delay(failures: Int): Long = minOf(300_000L, 2_000L shl (failures - 1).coerceIn(0, 10))
    }
}
