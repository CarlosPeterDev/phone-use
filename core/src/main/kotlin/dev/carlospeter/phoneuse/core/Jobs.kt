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

    /** At most [limit] bytes from [offset] on, never splitting a UTF-8 character, and the offset to ask for next. */
    @Synchronized
    fun read(offset: Long = 0, limit: Int = 24_000): Pair<String, Long> {
        var at = offset.coerceIn(0, total)
        val tailStart = total - tail.size
        val whole = tailStart <= head.size
        val first = if (whole) head + tail else head
        val out = StringBuilder()
        var left = limit
        fun take(from: ByteArray, start: Int): Int {
            var end = minOf(from.size, start + left)
            var lead = end - 1
            while (lead >= start && from[lead].toInt() and 0xC0 == 0x80) lead--
            if (lead >= start) {
                val b = from[lead].toInt() and 0xFF
                val needs = when { b >= 0xF0 -> 4; b >= 0xE0 -> 3; b >= 0xC0 -> 2; else -> 1 }
                if (lead + needs > end) end = lead
            }
            out.append(String(from, start, end - start))
            left -= end - start
            return end
        }
        if (at < first.size) {
            val reachesGap = !whole && at + left >= head.size
            at = take(first, at.toInt()).toLong()
            // A character cut by the dropped middle can never be completed.
            if (reachesGap) at = head.size.toLong()
        }
        if (!whole) {
            if (at >= head.size && at < tailStart) {
                out.append("\n[… ${tailStart - at} bytes not kept …]\n")
                at = tailStart
            }
            if (at >= tailStart && at < total && left > 0) {
                var from = (at - tailStart).toInt()
                while (from < tail.size && tail[from].toInt() and 0xC0 == 0x80) from++
                at = tailStart + take(tail, from)
            }
        }
        return out.toString() to at
    }
}

/** [INTERRUPTED] is a job the app's process ended under: how far it got is unknown, and it is never run again by itself. */
enum class JobStatus { QUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED, TIMED_OUT, INTERRUPTED }

class Job internal constructor(
    val id: Int, val type: String, val command: String, val requestId: String?, val timeoutSeconds: Int, val createdAt: Long,
    /** A fingerprint of the command as submitted; [command] of a job from an earlier run is redacted. */
    val hash: String = Secrets.sha256(command)
) {
    fun isFor(other: String) = hash == Secrets.sha256(other)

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

    /** Waits until there is stdout past [offset], the job ends, or [seconds] pass. */
    fun awaitOutput(offset: Long, seconds: Long) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
        while (!finished && stdout.total <= offset && System.nanoTime() < end) done.await(200, TimeUnit.MILLISECONDS)
    }

    /** True when the job ended within [seconds]. */
    fun await(seconds: Long): Boolean = done.await(seconds, TimeUnit.SECONDS)
}

/**
 * Runs long work apart from the request that asked for it. At most [maxRunning] run at once and the rest queue.
 * A request id that was already used returns the earlier job, so a retried request does not run twice.
 * Work ends with the app's process. [save] keeps a record of each job, without its output and with secrets
 * redacted, so the next run can say what was interrupted and still recognise a retried request.
 */
class Jobs(
    private val maxRunning: Int = 2, private val maxActive: Int = 8, private val keep: Int = 30,
    private val clock: () -> Long = System::currentTimeMillis, saved: String = "", private val save: (String) -> Unit = {}
) {
    private val jobs = LinkedHashMap<Int, Job>()
    private var next = 1
    /** Request ids of jobs that have left the history, so a late retry still does not run again. */
    private val spent = LinkedHashMap<String, Int>()
    private val workers = Executors.newFixedThreadPool(maxRunning) { Thread(it, "phoneuse-job").apply { isDaemon = true } }
    private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "phoneuse-job-timer").apply { isDaemon = true } }

    init {
        val state = runCatching { Json.parse(saved) as Map<*, *> }.getOrDefault(emptyMap<Any, Any>())
        (state["spent"] as? Map<*, *>)?.forEach { (id, number) ->
            (number as? Number)?.let { spent[id.toString()] = it.toInt(); next = maxOf(next, it.toInt() + 1) }
        }
        val records = state["jobs"] as? List<*> ?: emptyList<Any>()
        for (record in records) runCatching {
            val r = record as Map<*, *>
            fun long(key: String) = (r[key] as? Number)?.toLong() ?: 0L
            val job = Job(long("id").toInt(), r["type"] as String, r["command"] as String, r["request_id"] as? String,
                long("timeout").toInt(), long("created"), r["hash"] as String)
            job.startedAt = long("started")
            job.completedAt = long("completed")
            job.exitCode = (r["exit"] as? Number)?.toInt()
            job.status = JobStatus.valueOf(r["status"] as String)
            job.errorCode = r["error_code"] as? String
            job.errorMessage = r["error_message"] as? String
            if (job.status == JobStatus.QUEUED || job.status == JobStatus.RUNNING) {
                job.status = JobStatus.INTERRUPTED
                job.errorCode = "interrupted"
                job.errorMessage = "Phone Use was stopped while this was waiting or running. Check what it changed before running it again."
            }
            job.done.countDown()
            jobs[job.id] = job
            next = maxOf(next, job.id + 1)
        }
    }

    @Synchronized
    private fun persist() = runCatching {
        save(Json.write(mapOf("spent" to spent, "jobs" to jobs.values.map {
            mapOf("id" to it.id, "type" to it.type, "command" to Redact.text(it.command).take(500), "request_id" to it.requestId,
                "timeout" to it.timeoutSeconds, "created" to it.createdAt, "hash" to it.hash, "status" to it.status.name,
                "started" to it.startedAt, "completed" to it.completedAt, "exit" to it.exitCode,
                "error_code" to it.errorCode, "error_message" to it.errorMessage?.let(Redact::text))
        })))
    }

    /** Throws when [requestId] belongs to a job that already ran and is no longer kept. */
    @Synchronized
    fun checkNotSpent(requestId: String) {
        spent[requestId]?.let { throw ToolException("request_id_used", "That request already ran as job $it, whose result is no longer kept. It was not run again.") }
    }

    /** [work] writes to the job's output and returns the exit code. It throws [ToolException] when it cannot run. */
    @Synchronized
    fun submit(type: String, command: String, requestId: String?, timeoutSeconds: Int, work: (Job) -> Int?): Job {
        if (!requestId.isNullOrBlank()) jobs.values.firstOrNull { it.requestId == requestId }?.let {
            if (!it.isFor(command) || it.type != type) throw ToolException("request_id_reused", "That request_id was used for another command.")
            return it
        }
        if (!requestId.isNullOrBlank()) checkNotSpent(requestId)
        if (jobs.values.count { !it.finished } >= maxActive) throw ToolException("busy", "Too many commands are running or waiting. Cancel one first.")
        val job = Job(next++, type, command, requestId?.takeIf { it.isNotBlank() }, timeoutSeconds, clock())
        jobs[job.id] = job
        while (jobs.size > keep) {
            val old = jobs.values.firstOrNull { it.finished } ?: break
            old.requestId?.let { spent[it] = old.id }
            jobs.remove(old.id)
        }
        while (spent.size > 1000) spent.remove(spent.keys.first())
        persist()
        workers.execute { run(job, work) }
        return job
    }

    private fun run(job: Job, work: (Job) -> Int?) {
        var alarm: ScheduledFuture<*>? = null
        try {
            if (job.cancelRequested) { job.status = JobStatus.CANCELLED; return }
            job.startedAt = clock()
            job.status = JobStatus.RUNNING
            persist()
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
            persist()
            job.done.countDown()
        }
    }

    @Synchronized fun get(id: Int): Job? = jobs[id]
    @Synchronized fun list(): List<Job> = jobs.values.toList()

    fun cancel(id: Int): Job? = get(id)?.also { it.stop() }

    fun cancelAll() = list().forEach { it.stop() }
}
