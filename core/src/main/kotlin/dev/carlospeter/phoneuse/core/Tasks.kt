package dev.carlospeter.phoneuse.core

import java.io.File
import java.util.UUID

enum class Status(val label: String) {
    PENDING("Pending"), PLANNING("Planning"), RUNNING("Running"), WAITING("Waiting for approval"),
    PAUSED("Paused"), RECOVERING("Recovering"), COMPLETED("Completed"), FAILED("Failed"), CANCELLED("Cancelled");

    val finished get() = this == COMPLETED || this == FAILED || this == CANCELLED

    fun canBecome(next: Status): Boolean = when {
        next == this -> true
        // A finished task stays finished; a new request starts a new task.
        finished -> false
        next == PENDING -> false
        this == PENDING -> next == PLANNING || next == CANCELLED || next == FAILED || next == PAUSED
        this == PAUSED -> next == PLANNING || next == RUNNING || next == CANCELLED || next == FAILED
        else -> true
    }
}

enum class StepKind { INFO, PLAN, ACTION, RESULT, APPROVAL, ERROR, QUESTION, REPORT }

data class Step(val kind: StepKind, val text: String, val time: Long, val ok: Boolean = true) {
    fun toMap() = mapOf("kind" to kind.name, "text" to text, "time" to time, "ok" to ok)

    companion object {
        fun from(m: Map<String, Any?>) = Step(StepKind.entries.firstOrNull { it.name == m.str("kind") } ?: StepKind.INFO, m.str("text"), m.long("time"), m.bool("ok", true))
    }
}

/** A saved task. Everything needed to carry on after the process dies is in here, except screenshots. */
data class Task(
    val id: String,
    val request: String,
    val created: Long,
    val mode: Mode,
    val status: Status = Status.PENDING,
    val model: String = "",
    val steps: List<Step> = emptyList(),
    val history: List<Message> = emptyList(),
    val result: String = "",
    val error: String = "",
    val tokens: Long = 0,
    val cost: Double = 0.0,
    val rounds: Int = 0,
    /** The tool being run when last saved. If set after a restart, whether it happened is unknown. */
    val inFlight: String = "",
    val saved: Long = 0,
    /** Set once file contents were given to a model on this phone: no online model may continue the task. */
    val localOnly: Boolean = false,
    /** Facts the model chose to keep; sent with every request so shortened history loses nothing important. */
    val notes: String = ""
) {
    fun to(next: Status): Task {
        check(status.canBecome(next)) { "A task cannot go from ${status.label} to ${next.label}" }
        return copy(status = next)
    }

    fun toMap() = mapOf(
        "id" to id, "request" to request, "created" to created, "mode" to mode.name, "status" to status.name,
        "model" to model, "steps" to steps.map { it.toMap() }, "history" to history.map { messageToMap(it) },
        "result" to result, "error" to error, "tokens" to tokens, "cost" to cost, "rounds" to rounds, "inFlight" to inFlight, "saved" to saved, "localOnly" to localOnly, "notes" to notes
    )

    companion object {
        fun create(request: String, mode: Mode, now: Long) = Task(UUID.randomUUID().toString(), request.trim(), now, mode)

        fun from(m: Map<String, Any?>) = Task(
            m.str("id"), m.str("request"), m.long("created"),
            Mode.entries.firstOrNull { it.name == m.str("mode") } ?: Mode.REAL,
            Status.entries.firstOrNull { it.name == m.str("status") } ?: Status.FAILED,
            m.str("model"), m["steps"].asList().map { Step.from(it.asMap()) }, m["history"].asList().map { messageFrom(it.asMap()) },
            m.str("result"), m.str("error"), m.long("tokens"), m.num("cost") ?: 0.0, m.long("rounds").toInt(), m.str("inFlight"), m.long("saved"), m["localOnly"] == true, m.str("notes")
        )

        private fun messageToMap(m: Message): Map<String, Any?> = when (m) {
            is Message.User -> mapOf("role" to "user", "text" to m.text + if (m.images.isEmpty()) "" else "\n[image not saved]")
            is Message.Assistant -> mapOf(
                "role" to "assistant", "text" to m.text, "raw" to m.raw, "rawKind" to m.rawKind?.name,
                "calls" to m.calls.map { mapOf("id" to it.id, "name" to it.name, "args" to it.args) }
            )
            is Message.Results -> mapOf(
                "role" to "results",
                "results" to m.results.map { mapOf("id" to it.callId, "name" to it.name, "text" to it.text, "error" to it.isError) }
            )
        }

        private fun messageFrom(m: Map<String, Any?>): Message = when (m.str("role")) {
            "assistant" -> Message.Assistant(
                m.str("text"),
                m["calls"].asList().map { it.asMap() }.map { ToolCall(it.str("id"), it.str("name"), it["args"].asMap()) },
                m["raw"], ProviderKind.entries.firstOrNull { it.name == m.str("rawKind") }
            )
            "results" -> Message.Results(m["results"].asList().map { it.asMap() }.map { ToolResult(it.str("id"), it.str("name"), it.str("text"), it.bool("error")) })
            else -> Message.User(m.str("text"))
        }
    }
}

/** One file per task, replaced in one step so a crash leaves either the old or the new version. */
class TaskStore(private val folder: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val id = Regex("[A-Za-z0-9-]{1,64}")

    private fun file(taskId: String): File {
        require(id.matches(taskId)) { "Bad task id" }
        return File(folder, "$taskId.json")
    }

    @Synchronized
    fun save(task: Task): Task {
        folder.mkdirs()
        val stamped = task.copy(saved = clock())
        val temp = File(folder, "${task.id}.tmp")
        temp.writeText(Json.write(stamped.toMap()))
        check(temp.renameTo(file(task.id))) { "Could not save the task" }
        return stamped
    }

    @Synchronized
    fun load(taskId: String): Task? = file(taskId).takeIf { it.isFile }?.let { runCatching { Task.from(Json.obj(it.readText())) }.getOrNull() }

    /** Newest first. */
    @Synchronized
    fun all(): List<Task> = (folder.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray())
        .mapNotNull { runCatching { Task.from(Json.obj(it.readText())) }.getOrNull() }
        .sortedByDescending { it.created }

    @Synchronized
    fun delete(taskId: String) { file(taskId).delete() }

    @Synchronized
    fun clear() { folder.listFiles()?.forEach { it.delete() } }

    /**
     * Called when the app starts: tasks left running were interrupted. They are paused, never restarted
     * on their own, and a half-done action is marked so it is checked before being repeated.
     */
    fun recover(): List<Task> = all().filter { !it.status.finished && it.status != Status.PAUSED && it.status != Status.PENDING }.map { task ->
        val note = if (task.inFlight.isEmpty()) "Interrupted. Resume to continue."
        else "Interrupted during \"${task.inFlight}\". It may or may not have happened."
        save(task.copy(status = Status.PAUSED, steps = task.steps + Step(StepKind.ERROR, note, clock(), ok = false)))
    }
}
