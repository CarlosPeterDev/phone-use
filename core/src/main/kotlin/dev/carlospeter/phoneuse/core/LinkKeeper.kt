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
 * Keeps a connection to Wireless debugging whenever Android's switch is on, whether or not anything is using it:
 * some phones switch it off again when nothing connects. It holds no Android types, so the whole behaviour is
 * tested on a computer. Every function must be called from one thread; [Host.connect] may block it.
 */
class LinkKeeper(private val host: Host) {
    interface Host {
        /** There is a key from an earlier pairing. Android never accepts a key it has not paired with. */
        fun hasKey(): Boolean
        fun wifi(): Boolean
        /** Android's switch, or null when this phone does not say. */
        fun wireless(): Boolean?
        /** A connection is held and still open. It must not send anything. */
        fun healthy(): Boolean
        /** Connects and keeps the connection. [search] allows looking through this phone's ports, which costs more. */
        fun connect(announced: Int?, search: Boolean): Attempt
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
    /** The one port search allowed since something last changed has been used. */
    private var searched = false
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
        set(LinkState.DISABLED, "Stopped.")
    }

    /** Something outside changed. [fresh] forgets earlier failures, because they say nothing about the new situation. */
    fun refresh(fresh: Boolean = true) {
        if (!running) return
        if (fresh) reset()
        evaluate()
    }

    /** Android turned the key down somewhere else, such as while running a command. */
    fun rejected() {
        if (!running) return
        unschedule()
        refused("Android did not accept the key. Pair again.")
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
        rejected = false
        // Something changed, so the port may have too.
        searched = false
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

    /** Nothing to connect to. [look] checks the switch again shortly, for phones that do not report its change. */
    private fun rest(next: LinkState, why: String, look: Boolean) {
        unschedule()
        listen(false)
        host.disconnect()
        // Whatever was advertised before is stale by the time there is something to try again.
        announced = null
        failures = 0
        rejected = false
        searched = false
        set(next, why)
        if (look) after(POLL_MS) { evaluate() }
    }

    private fun after(millis: Long, work: () -> Unit) {
        cancel = host.later(millis) { cancel = null; work() }
    }

    private fun evaluate() {
        if (!running) return
        if (!host.hasKey()) return rest(LinkState.PERMISSION_REQUIRED, "Phone Use is not paired with Wireless debugging.", false)
        val switch = host.wireless()
        if (switch == false) {
            return if (!host.wifi()) rest(LinkState.NETWORK_UNAVAILABLE, "Wi-Fi is off. Wireless debugging needs it.", true)
            else rest(LinkState.DISABLED, "Wireless debugging is off in Developer options.", true)
        }
        if (host.healthy()) {
            failures = 0
            rejected = false
            listen(false)
            unschedule()
            set(LinkState.CONNECTED, "")
            // Only asks the open socket whether it is still open.
            after(CHECK_MS) { evaluate() }
            return
        }
        if (switch == null && !host.wifi()) return rest(LinkState.NETWORK_UNAVAILABLE, "Wi-Fi is off. Wireless debugging needs it.", true)
        if (state == LinkState.CONNECTED) {
            host.disconnect()
            announced = null
            reset()
        }
        listen(true)
        if (cancel != null) return
        if (rejected) return after(REJECTED_MS) { attempt() }
        if (announced != null) return attempt()
        set(LinkState.DISCOVERING, "Looking for Wireless debugging.")
        after(DISCOVERY_MS) { attempt() }
    }

    private fun attempt() {
        if (!running || !host.hasKey() || host.wireless() == false || host.healthy()) return evaluate()
        unschedule()
        if (!rejected) set(LinkState.CONNECTING, "Connecting.")
        val search = !searched && failures >= SEARCH_AFTER && host.wireless() == true
        if (search) searched = true
        // An attempt that throws must still lead to the next one, or the connection would never be tried again.
        val result = try {
            host.connect(announced, search)
        } catch (e: Exception) {
            Attempt.Failed("Could not connect (${e.javaClass.simpleName}).")
        }
        when (result) {
            // A connection that closed at once is a failure, or this would go round without waiting.
            Attempt.Connected -> if (host.healthy()) evaluate() else failed("The connection closed at once.")
            is Attempt.Rejected -> refused(result.why)
            is Attempt.Failed -> failed(result.why)
        }
    }

    private fun refused(why: String) {
        rejected = true
        host.disconnect()
        set(LinkState.AUTHENTICATION_FAILED, why)
        listen(true)
        after(REJECTED_MS) { attempt() }
    }

    private fun failed(why: String) {
        if (rejected) return refused(detail)
        failures++
        set(LinkState.RETRY_WAIT, why)
        // With a switch that cannot be read it may simply be off, so those phones are asked less often.
        val wait = if (failures > SEARCH_AFTER && host.wireless() == null) REJECTED_MS else delay(failures)
        after(wait) {
            // A lookup that failed to resolve is never retried by Android, so listening starts again.
            listen(false)
            listen(true)
            attempt()
        }
    }

    companion object {
        const val DISCOVERY_MS = 500L
        const val POLL_MS = 5_000L
        const val CHECK_MS = 15_000L
        const val REJECTED_MS = 60_000L
        /** Failures before the ports are searched. */
        const val SEARCH_AFTER = 2
        fun delay(failures: Int): Long = minOf(15_000L, 1_000L shl (failures - 1).coerceIn(0, 10))
    }
}
