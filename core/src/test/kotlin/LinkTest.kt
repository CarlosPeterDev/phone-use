import dev.carlospeter.phoneuse.core.*

private class Phone : LinkKeeper.Host {
    var allowed = true
    var paired = true
    var wifi = true
    var switch: Boolean? = true
    var open = false
    var closesAtOnce = false
    var result: (Int?) -> Attempt = { if (switch != false && it != null) Attempt.Connected else Attempt.Failed("no port") }
    val ports = mutableListOf<Int?>()
    var listening = false
    var now = 0L
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    val pending get() = timers.size

    override fun allowed() = allowed
    override fun paired() = paired
    override fun wifi() = wifi
    override fun wireless() = switch
    override fun healthy() = open
    override fun connect(announced: Int?): Attempt {
        ports += announced
        return result(announced).also { if (it == Attempt.Connected) open = !closesAtOnce }
    }
    override fun disconnect() { open = false }
    override fun discovery(on: Boolean) { listening = on }
    override fun later(millis: Long, work: () -> Unit): () -> Unit {
        val timer = (now + millis) to work
        timers += timer
        return { timers.remove(timer) }
    }
    override fun changed(state: LinkState, detail: String) {}

    fun pass(millis: Long) {
        val end = now + millis
        while (true) {
            val next = timers.filter { it.first <= end }.minByOrNull { it.first } ?: break
            timers.remove(next)
            now = next.first
            next.second()
        }
        now = end
    }
}

/** The Wireless debugging connection: discovery, recovery, and staying quiet. */
fun links(check: (Boolean, String) -> Unit) {
    fun setup(change: Phone.() -> Unit = {}): Pair<Phone, LinkKeeper> {
        val phone = Phone().apply(change)
        return phone to LinkKeeper(phone).apply { start() }
    }

    // Off at start, switched on later.
    setup { switch = false }.let { (p, k) ->
        p.pass(3_600_000)
        check(k.state == LinkState.DISABLED && p.ports.isEmpty() && p.pending == 0 && !p.listening, "off: no attempts, timers or listening")
        p.switch = true
        k.refresh()
        check(k.state == LinkState.DISCOVERING && p.listening, "switched on: listening")
        k.announced(40001)
        check(k.state == LinkState.CONNECTED && p.ports == listOf(40001) && !p.listening, "connects to the advertised port")
    }
    // Already paired, healthy: never connects twice, even across network changes.
    setup().let { (p, k) ->
        k.announced(40001)
        repeat(5) { k.refresh() }
        k.announced(40001)
        p.pass(3_600_000)
        check(k.state == LinkState.CONNECTED && p.ports.size == 1, "a healthy connection is left alone")
        p.open = false
        p.pass(LinkKeeper.CHECK_MS)
        check(k.state == LinkState.DISCOVERING, "a dropped connection is noticed")
        k.announced(40002)
        check(k.state == LinkState.CONNECTED && p.ports.last() == 40002, "and recovered on the new port")
    }
    // Wi-Fi off and on, then another network.
    setup().let { (p, k) ->
        k.announced(40001)
        p.wifi = false; p.switch = false; p.open = false
        k.refresh()
        check(k.state == LinkState.NETWORK_UNAVAILABLE && p.pending == 0, "Wi-Fi off: waits without timers")
        p.wifi = true
        k.refresh()
        check(k.state == LinkState.DISABLED, "Android leaves Wireless debugging off after Wi-Fi returns")
        p.switch = true
        k.refresh()
        k.announced(41000)
        check(k.state == LinkState.CONNECTED && p.ports.last() == 41000, "new network, new port")
        p.switch = false
        k.refresh()
        check(k.state == LinkState.DISABLED && !p.open, "switched off by hand: disconnected")
    }
    // mDNS unavailable and nothing works: bounded.
    setup().let { (p, k) ->
        p.pass(24 * 3_600_000L)
        check(k.state == LinkState.RETRY_WAIT && p.ports.size == LinkKeeper.MAX_FAILURES && p.pending == 0, "retries stop: ${p.ports.size}")
        k.refresh()
        p.pass(LinkKeeper.DISCOVERY_MS)
        check(p.ports.size == LinkKeeper.MAX_FAILURES + 1, "a change starts them again")
    }
    check((1..8).map(LinkKeeper::delay).let { it == it.sorted() && it.first() == 2_000L && it.last() <= 300_000L }, "backoff grows and is capped")
    // mDNS unavailable, but the last port still works (as after the process is recreated).
    setup { result = { Attempt.Connected } }.let { (p, k) ->
        p.pass(LinkKeeper.DISCOVERY_MS)
        check(k.state == LinkState.CONNECTED && p.ports == listOf<Int?>(null), "connects without an advertisement")
    }
    // The same advertisement again does not cut a wait short.
    setup { result = { Attempt.Failed("refused") } }.let { (p, k) ->
        k.announced(40001)
        repeat(10) { k.announced(40001) }
        check(p.ports.size == 1, "no hammering")
        p.result = { Attempt.Connected }
        k.announced(null)
        k.announced(40001)
        check(k.state == LinkState.CONNECTED, "service rediscovery connects at once")
    }
    // Android rejects the key.
    setup().let { (p, k) ->
        p.result = { p.paired = false; Attempt.Rejected("rejected") }
        k.announced(40001)
        p.pass(3_600_000)
        k.refresh()
        check(k.state == LinkState.AUTHENTICATION_FAILED && p.ports.size == 1 && p.pending == 0, "rejected: stops until paired again")
        p.paired = true
        p.result = { Attempt.Connected }
        k.refresh()
        p.pass(LinkKeeper.DISCOVERY_MS)
        check(k.state == LinkState.CONNECTED, "pairing again recovers")
    }
    // A connection that closes as soon as it opens waits like any failure.
    setup { closesAtOnce = true; result = { Attempt.Connected } }.let { (p, k) ->
        k.announced(40001)
        check(k.state == LinkState.RETRY_WAIT && p.ports.size == 1, "no tight loop")
    }
    // A command finds out that the key is no longer trusted.
    setup().let { (p, k) ->
        k.announced(40001)
        p.paired = false
        k.rejected()
        check(k.state == LinkState.AUTHENTICATION_FAILED && !p.open && p.pending == 0, "a rejection from a command is shown")
    }
    // Not allowed, not paired, stopped.
    setup { allowed = false }.let { (p, k) -> check(k.state == LinkState.DISABLED && !p.listening && p.pending == 0, "not allowed") }
    setup { paired = false }.let { (p, k) -> check(k.state == LinkState.PERMISSION_REQUIRED && p.ports.isEmpty(), "not paired") }
    setup().let { (p, k) ->
        k.announced(40001)
        k.stop()
        k.announced(40002)
        k.refresh()
        check(!p.open && !p.listening && p.pending == 0 && p.ports.size == 1, "stopping leaves nothing running")
    }

    // Debugging commands: the current user only, and honest errors.
    check(AdbCommands.read(AdbCommands.Read.PACKAGES, "", 10) == "pm list packages -3 --user 10", "packages asks for one user")
    fun why(out: String, what: AdbCommands.Read? = null) = AdbCommands.failure(what, 1, out).first
    check(why("java.lang.SecurityException: Shell does not have permission to access user 10") == "permission_denied", "security exception")
    check(why("ls: /sdcard/Android/data/x: Permission denied") == "permission_denied", "permission denied")
    check(why("ls: /sdcard/nope: No such file or directory") == "not_found", "missing path")
    check(why("", AdbCommands.Read.PACKAGE_INFO) == "not_found", "missing app")
    check(why("boom") == "adb_failed", "anything else")
}
