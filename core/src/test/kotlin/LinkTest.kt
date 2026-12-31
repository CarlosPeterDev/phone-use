import dev.carlospeter.phoneuse.core.*

private class Phone : LinkKeeper.Host {
    var key = true
    var wifi = true
    var switch: Boolean? = true
    var open = false
    var closesAtOnce = false
    var result: (Int?) -> Attempt = { if (switch != false && it != null) Attempt.Connected else Attempt.Failed("no port") }
    val ports = mutableListOf<Int?>()
    var searches = 0
    var listening = false
    var now = 0L
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    val pending get() = timers.size

    override fun hasKey() = key
    override fun wifi() = wifi
    override fun wireless() = switch
    override fun healthy() = open
    override fun connect(announced: Int?, search: Boolean): Attempt {
        ports += announced
        if (search) searches++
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

/** The Wireless debugging connection: connecting whenever the switch is on, and recovering. */
fun links(check: (Boolean, String) -> Unit) {
    fun setup(change: Phone.() -> Unit = {}): Pair<Phone, LinkKeeper> {
        val phone = Phone().apply(change)
        return phone to LinkKeeper(phone).apply { start() }
    }

    // Off at start, switched on later, with nothing telling the keeper.
    setup { switch = false }.let { (p, k) ->
        p.pass(60_000)
        check(k.state == LinkState.DISABLED && p.ports.isEmpty() && p.pending == 1 && !p.listening, "off: only the switch is looked at")
        p.switch = true
        p.result = { Attempt.Connected }
        p.pass(LinkKeeper.POLL_MS + LinkKeeper.DISCOVERY_MS)
        check(k.state == LinkState.CONNECTED && p.ports.size == 1, "switched on: connected within seconds")
    }
    // Healthy: never connects twice. Dropped: comes back.
    setup().let { (p, k) ->
        k.announced(40001)
        repeat(5) { k.refresh() }
        p.pass(3_600_000)
        check(k.state == LinkState.CONNECTED && p.ports.size == 1, "a healthy connection is left alone")
        p.open = false
        p.pass(LinkKeeper.CHECK_MS)
        k.announced(40002)
        check(k.state == LinkState.CONNECTED && p.ports.last() == 40002, "a dropped one is recovered")
        p.switch = false
        k.refresh()
        check(k.state == LinkState.DISABLED && !p.open, "switched off by hand: disconnected")
        p.wifi = false
        k.refresh()
        check(k.state == LinkState.NETWORK_UNAVAILABLE, "no Wi-Fi")
        p.wifi = true; p.switch = true
        k.refresh()
        k.announced(41000)
        check(k.state == LinkState.CONNECTED && p.ports.last() == 41000, "new network, new port")
    }
    // Nothing is announced: it keeps trying while the switch is on, and searches the ports once.
    setup().let { (p, k) ->
        p.pass(600_000)
        check(p.ports.size in 35..50 && p.searches == 1, "keeps trying, one search: ${p.ports.size}/${p.searches}")
        k.refresh()
        p.pass(60_000)
        check(p.searches == 2, "a network change allows another search")
        p.switch = false
        k.refresh()
        val before = p.ports.size
        p.pass(600_000)
        check(p.ports.size == before, "no attempts while off")
        p.switch = true
        p.pass(60_000)
        check(p.searches == 3, "one more search the next time")
    }
    check((1..20).map(LinkKeeper::delay).let { it.first() == 1_000L && it.max() == 15_000L }, "quick at first, then every 15 s")
    // A switch that cannot be read is asked less often.
    setup { switch = null }.let { (p, _) ->
        p.pass(600_000)
        check(p.ports.size < 15 && p.searches == 0, "unknown switch: ${p.ports.size}")
    }
    // Android refuses the key: tried again slowly, and it recovers if Android accepts it.
    setup().let { (p, k) ->
        p.result = { Attempt.Rejected("rejected") }
        k.announced(40001)
        p.pass(300_000)
        check(k.state == LinkState.AUTHENTICATION_FAILED && p.ports.size == 6, "refused: once a minute, got ${p.ports.size}")
        p.result = { Attempt.Connected }
        p.pass(LinkKeeper.REJECTED_MS)
        check(k.state == LinkState.CONNECTED, "accepted later")
        k.rejected()
        check(k.state == LinkState.AUTHENTICATION_FAILED && !p.open, "a rejection from a command is shown")
    }
    // A connection that closes as soon as it opens waits like any failure.
    setup { closesAtOnce = true; result = { Attempt.Connected } }.let { (p, k) ->
        k.announced(40001)
        check(k.state == LinkState.RETRY_WAIT && p.ports.size == 1, "no tight loop")
    }
    // An attempt that throws is a failure like any other, and is tried again.
    setup { result = { throw IllegalStateException("boom") } }.let { (p, k) ->
        k.announced(40001)
        check(k.state == LinkState.RETRY_WAIT, "a thrown attempt is reported")
        p.result = { Attempt.Connected }
        p.pass(60_000)
        check(k.state == LinkState.CONNECTED, "and the next one still happens")
    }
    // Never paired, stopped.
    setup { key = false }.let { (p, k) -> check(k.state == LinkState.PERMISSION_REQUIRED && p.ports.isEmpty() && p.pending == 0, "never paired") }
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
