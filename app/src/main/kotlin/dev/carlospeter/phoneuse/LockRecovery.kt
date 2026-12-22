package dev.carlospeter.phoneuse

import android.content.Context
import android.os.Build
import dev.carlospeter.phoneuse.core.LockGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.concurrent.thread

/**
 * "Test Lock Recovery": the owner locks and unlocks by hand, and a harmless test task has to be held while
 * locked and resume afterwards. It uses the same [LockGate] as real tasks, with its own instance.
 */
object LockRecovery {
    enum class Step { IDLE, WAITING_FOR_LOCK, WAITING_FOR_UNLOCK, PASSED, FAILED }
    data class State(val step: Step = Step.IDLE, val detail: String = "")

    val state = MutableStateFlow(State())
    @Volatile private var runner: Thread? = null
    @Volatile private var gate: LockGate? = null

    fun start(context: Context) {
        val app = context.applicationContext as App
        cancel()
        state.value = State(Step.WAITING_FOR_LOCK)
        runner = thread(isDaemon = true, name = "phoneuse-locktest") {
            val self = Thread.currentThread()
            fun finish(step: Step, detail: String) {
                if (runner !== self) return
                state.value = State(step, detail)
                app.config.log("Lock recovery test: $step $detail")
            }
            val deadline = System.currentTimeMillis() + 180_000
            try {
                while (!Lock.locked(app)) {
                    if (System.currentTimeMillis() > deadline) return@thread finish(Step.FAILED, "The phone was not locked within 3 minutes.")
                    Thread.sleep(300)
                }
                val locks = System.currentTimeMillis()
                val test = LockGate({ Lock.locked(app) })
                gate = test
                test.hold(listOf(mapOf("action" to "test")))
                Lock.tellOwner(app, true)
                app.config.log("Lock recovery test: lock detected")
                state.value = State(Step.WAITING_FOR_UNLOCK, "Lock detected. Test task held.")
                when (test.await(180_000)) {
                    LockGate.Wait.TIMEOUT -> finish(Step.FAILED, "Lock detected, but no unlock within 3 minutes.")
                    LockGate.Wait.CANCELLED -> finish(Step.FAILED, "Cancelled.")
                    LockGate.Wait.UNLOCKED ->
                        if (test.take().singleOrNull()?.get("action") == "test") finish(
                            Step.PASSED,
                            "Lock detected, unlock detected after ${(System.currentTimeMillis() - locks) / 1000}s, and the held test task resumed." +
                                if (Lock.secure(app)) "" else " Note: no PIN, pattern or password is set on this phone."
                        ) else finish(Step.FAILED, "Unlocked, but the test task was not handed back.")
                }
            } catch (e: InterruptedException) {
                return@thread
            } finally {
                Lock.tellOwner(app, false)
            }
        }
    }

    fun cancel() {
        gate?.cancel()
        runner?.interrupt()
        runner = null
        state.value = State()
    }

    val limitations = listOf(
        "Phone Use never unlocks: you unlock with your PIN, pattern, password or fingerprint on Android's screen.",
        "A held task is kept for 10 minutes and dropped if you cancel it, pause or stop the session.",
        "The AI app must call wait_for_unlock to resume; the phone cannot push a message into your chat.",
        "Some ${Build.MANUFACTURER} battery settings can pause apps while locked. If this test fails, set Phone Use to unrestricted battery use."
    )
}
