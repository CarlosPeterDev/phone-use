package dev.carlospeter.phoneuse.core

/**
 * Keeps the work that could not run because the phone was locked, and waits for the owner to unlock it.
 * It only ever watches [locked]; nothing here can unlock a phone.
 */
class LockGate(
    val locked: () -> Boolean,
    /** Tells the owner that unlocking is needed (true), or takes that message away (false). */
    private val notifyOwner: (Boolean) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    private val pollMs: Long = 400
) {
    enum class Wait { UNLOCKED, TIMEOUT, CANCELLED }

    private var steps: List<Map<String, Any?>> = emptyList()
    private var since = 0L
    @Volatile private var cancels = 0

    /** Remembers [work] to run after the next unlock, and asks the owner to unlock. */
    fun hold(work: List<Map<String, Any?>>) {
        synchronized(this) {
            steps = work
            since = clock()
        }
        notifyOwner(true)
    }

    /** The steps still waiting. Work older than [KEEP_MS] is dropped, because the screen it was meant for is long gone. */
    @Synchronized
    fun pending(): List<Map<String, Any?>> {
        if (steps.isNotEmpty() && clock() - since > KEEP_MS) steps = emptyList()
        return steps
    }

    /** Hands the waiting steps over once, and only while the phone is unlocked. */
    fun take(): List<Map<String, Any?>> {
        if (locked()) return emptyList()
        val work = synchronized(this) { pending().also { steps = emptyList() } }
        notifyOwner(false)
        return work
    }

    /** Drops the waiting steps and ends any wait, for example when the owner presses Cancel or Stop. */
    fun cancel() {
        synchronized(this) {
            cancels++
            steps = emptyList()
        }
        notifyOwner(false)
    }

    /** Forgets held work that something newer has replaced. */
    fun clear() {
        synchronized(this) { steps = emptyList() }
        notifyOwner(false)
    }

    fun await(timeoutMs: Long): Wait {
        val started = cancels
        val end = clock() + timeoutMs
        while (true) {
            if (cancels != started) return Wait.CANCELLED
            if (!locked()) return Wait.UNLOCKED
            if (clock() >= end) return Wait.TIMEOUT
            try {
                Thread.sleep(pollMs)
            } catch (e: InterruptedException) {
                return Wait.CANCELLED
            }
        }
    }

    companion object {
        const val KEEP_MS = 10 * 60_000L
    }
}
