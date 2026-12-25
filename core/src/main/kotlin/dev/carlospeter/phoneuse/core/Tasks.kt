package dev.carlospeter.phoneuse.core

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

data class Call(val tool: String, val at: Long, val durationMs: Long, val outcome: String)

/** One stretch of AI work. [status] is null while it runs. [reported] is true when the client said how it ended. */
data class Task(
    val id: Long, val started: Long, val calls: List<Call> = emptyList(),
    val ended: Long = 0, val status: String? = null, val summary: String = "", val reported: Boolean = false
)

/**
 * Decides when an AI task has finished: when the client calls `report_task_status`, or, for clients that do
 * not, when no tool call arrives for [idleSeconds]. [announce] receives only the state, never chat text.
 */
class TaskTracker(
    private val idleSeconds: () -> Int,
    private val announce: (Task) -> Unit,
    private val changed: (List<Task>) -> Unit = {},
    restored: List<Task> = emptyList(),
    private val clock: () -> Long = System::currentTimeMillis,
    /** True while work is waiting on the owner, such as an unlock, so silence does not mean the task ended. */
    private val holding: () -> Boolean = { false }
) {
    private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "phoneuse-idle").apply { isDaemon = true } }
    private val tasks = ArrayList(restored)
    private var idle: ScheduledFuture<*>? = null
    private var inFlight = 0

    @Synchronized fun history(): List<Task> = tasks.toList()

    private fun active() = tasks.lastOrNull()?.takeIf { it.status == null }

    @Synchronized
    fun begin() {
        idle?.cancel(false)
        inFlight++
        if (active() == null) {
            tasks.add(Task(clock(), clock()))
            while (tasks.size > 30) tasks.removeAt(0)
            changed(history())
        }
    }

    @Synchronized
    fun end(call: Call) {
        inFlight = maxOf(0, inFlight - 1)
        val task = active() ?: return
        tasks[tasks.lastIndex] = task.copy(calls = (task.calls + call).takeLast(200))
        changed(history())
        if (inFlight == 0) arm(task.id)
    }

    private fun arm(id: Long) {
        idle?.cancel(false)
        idle = timer.schedule({ expire(id) }, idleSeconds().coerceIn(1, 600).toLong(), TimeUnit.SECONDS)
    }

    @Synchronized
    private fun expire(id: Long) {
        val task = active()?.takeIf { it.id == id } ?: return
        if (inFlight > 0) return
        if (holding()) return arm(id)
        finish(task, "finished", "", reported = false)
    }

    @Synchronized
    fun report(status: String, summary: String) {
        idle?.cancel(false)
        val last = tasks.lastOrNull()
        val task = active()
        when {
            task != null -> finish(task, status, summary, reported = true)
            // The report came after the idle timer had already announced the end: correct the record and
            // announce again, because the timer only guessed and this is the client saying so.
            last != null && !last.reported && clock() - last.ended < 120_000 -> {
                tasks[tasks.lastIndex] = last.copy(status = status, summary = summary.take(300), reported = true)
                changed(history())
                announce(tasks.last())
            }
            else -> {
                tasks.add(Task(clock(), clock()))
                finish(tasks.last(), status, summary, reported = true)
            }
        }
    }

    /** Ends the running task, for example when the owner presses Stop. */
    @Synchronized
    fun stop() {
        idle?.cancel(false)
        inFlight = 0
        val task = active() ?: return
        tasks[tasks.lastIndex] = task.copy(ended = clock(), status = "stopped")
        changed(history())
    }

    private fun finish(task: Task, status: String, summary: String, reported: Boolean) {
        tasks[tasks.lastIndex] = task.copy(ended = clock(), status = status, summary = summary.take(300), reported = reported)
        changed(history())
        announce(tasks.last())
    }

    fun close() { timer.shutdownNow() }

    companion object {
        fun encode(tasks: List<Task>): String = Json.write(tasks.map { t ->
            listOf(t.id, t.started, t.ended, t.status, t.summary, t.reported, t.calls.map { listOf(it.tool, it.at, it.durationMs, it.outcome) })
        })

        fun decode(text: String): List<Task> = runCatching {
            Json.parse(text).asList().map { row ->
                val r = row.asList()
                fun n(v: Any?) = (v as Number).toLong()
                Task(n(r[0]), n(r[1]), r[6].asList().map { c ->
                    val x = c.asList()
                    Call(x[0] as String, n(x[1]), n(x[2]), x[3] as String)
                }, n(r[2]), r[3] as String?, r[4] as String, r[5] as Boolean)
            }
        }.getOrDefault(emptyList())
    }
}
