package dev.carlospeter.phoneuse.core

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Output of bounded size: the start is kept, and the most recent part. Offsets count every byte ever written. */
class BoundedLog(private val headLimit: Int = 32_000, private val tailLimit: Int = 96_000) {
    private var head = ByteArray(0)
    private var tail = ByteArray(0)
    var total = 0L
        private set

    @Synchronized
    fun append(bytes: ByteArray) {
        total += bytes.size
        val room = minOf(bytes.size, headLimit - head.size)
        if (room > 0) head += bytes.copyOfRange(0, room)
        if (bytes.size > room) {
            tail += bytes.copyOfRange(room, bytes.size)
            if (tail.size > tailLimit) tail = tail.copyOfRange(tail.size - tailLimit, tail.size)
        }
    }

    /** At most [limit] bytes from [offset] on, and the offset to ask for next. */
    @Synchronized
    fun read(offset: Long = 0, limit: Int = 24_000): Pair<String, Long> {
        var at = offset.coerceIn(0, total)
        val tailStart = total - tail.size
        val out = StringBuilder()
        if (at < head.size) {
            val end = minOf(head.size.toLong(), at + limit)
            out.append(String(head, at.toInt(), (end - at).toInt()))
            at = end
        }
        if (at >= head.size && at < tailStart) {
            out.append("\n[… ${tailStart - at} bytes not kept …]\n")
            at = tailStart
        }
        val left = limit - (at - offset.coerceIn(0, total)).coerceAtMost(limit.toLong()).toInt()
        if (at >= tailStart && at < total && left > 0) {
            val from = (at - tailStart).toInt()
            val count = minOf(tail.size - from, left)
            out.append(String(tail, from, count))
            at += count
        }
        return out.toString() to at
    }
}

enum class JobStatus { QUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED, TIMED_OUT }

class Job internal constructor(
    val id: Int, val type: String, val command: String, val requestId: String?, val timeoutSeconds: Int, val createdAt: Long
) {
    val stdout = BoundedLog()
    val stderr = BoundedLog()
    @Volatile var status = JobStatus.QUEUED
        internal set
    @Volatile var startedAt = 0L
        internal set
    @Volatile var completedAt = 0L
        internal set
    @Volatile var exitCode: Int? = null
        internal set
    @Volatile var errorCode: String? = null
        internal set
    @Volatile var errorMessage: String? = null
        internal set
    @Volatile var cancelRequested = false
        private set
    @Volatile internal var timedOut = false
    private var onCancel: (() -> Unit)? = null
    internal val done = CountDownLatch(1)

    val finished get() = done.count == 0L

    /** [action] runs once when the job is cancelled or times out, to stop the real work. */
    @Synchronized
    fun onCancel(action: () -> Unit) {
        if (cancelRequested) action() else onCancel = action
    }

    @Synchronized
    internal fun stop() {
        if (cancelRequested || finished) return
        cancelRequested = true
        onCancel?.let { runCatching(it) }
    }

    /** True when the job ended within [seconds]. */
    fun await(seconds: Long): Boolean = done.await(seconds, TimeUnit.SECONDS)
}

/**
 * Runs long work apart from the request that asked for it. At most [maxRunning] run at once and the rest queue.
 * A request id that was already used returns the earlier job, so a retried request does not run twice.
 * Jobs live in memory: they end with the app's process.
 */
class Jobs(private val maxRunning: Int = 2, private val maxActive: Int = 8, private val keep: Int = 30, private val clock: () -> Long = System::currentTimeMillis) {
    private val jobs = LinkedHashMap<Int, Job>()
    private var next = 1
    private val workers = Executors.newFixedThreadPool(maxRunning) { Thread(it, "phoneuse-job").apply { isDaemon = true } }
    private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "phoneuse-job-timer").apply { isDaemon = true } }

    /** [work] writes to the job's output and returns the exit code. It throws [ToolException] when it cannot run. */
    @Synchronized
    fun submit(type: String, command: String, requestId: String?, timeoutSeconds: Int, work: (Job) -> Int?): Job {
        if (!requestId.isNullOrBlank()) jobs.values.firstOrNull { it.requestId == requestId }?.let {
            if (it.command != command || it.type != type) throw ToolException("request_id_reused", "That request_id was used for another command.")
            return it
        }
        if (jobs.values.count { !it.finished } >= maxActive) throw ToolException("busy", "Too many commands are running or waiting. Cancel one first.")
        val job = Job(next++, type, command, requestId?.takeIf { it.isNotBlank() }, timeoutSeconds, clock())
        jobs[job.id] = job
        while (jobs.size > keep) jobs.values.firstOrNull { it.finished }?.let { jobs.remove(it.id) } ?: break
        workers.execute { run(job, work) }
        return job
    }

    private fun run(job: Job, work: (Job) -> Int?) {
        var alarm: ScheduledFuture<*>? = null
        try {
            if (job.cancelRequested) { job.status = JobStatus.CANCELLED; return }
            job.startedAt = clock()
            job.status = JobStatus.RUNNING
            alarm = timer.schedule({ job.timedOut = true; job.stop() }, job.timeoutSeconds.toLong(), TimeUnit.SECONDS)
            val code = work(job)
            job.exitCode = code
            job.status = when {
                job.timedOut -> JobStatus.TIMED_OUT
                job.cancelRequested -> JobStatus.CANCELLED
                code == 0 -> JobStatus.SUCCEEDED
                else -> JobStatus.FAILED
            }
            if (job.status == JobStatus.FAILED) {
                job.errorCode = if (code == null) "no_exit_status" else "nonzero_exit"
                job.errorMessage = if (code == null) "The shell closed without an exit status." else "The command exited with $code."
            }
        } catch (e: Exception) {
            job.status = when { job.timedOut -> JobStatus.TIMED_OUT; job.cancelRequested -> JobStatus.CANCELLED; else -> JobStatus.FAILED }
            if (job.status == JobStatus.FAILED) {
                job.errorCode = (e as? ToolException)?.code ?: "failed"
                job.errorMessage = e.message ?: e.javaClass.simpleName
            }
        } finally {
            alarm?.cancel(false)
            if (job.status == JobStatus.TIMED_OUT) { job.errorCode = "timeout"; job.errorMessage = "Stopped after ${job.timeoutSeconds} seconds." }
            if (job.status == JobStatus.CANCELLED) { job.errorCode = "cancelled"; job.errorMessage = "Stopped before it finished." }
            job.completedAt = clock()
            job.done.countDown()
        }
    }

    @Synchronized fun get(id: Int): Job? = jobs[id]
    @Synchronized fun list(): List<Job> = jobs.values.toList()

    fun cancel(id: Int): Job? = get(id)?.also { it.stop() }

    fun cancelAll() = list().forEach { it.stop() }
}
