package dev.carlospeter.phoneuse

import android.os.Build
import dev.carlospeter.phoneuse.adb.AdbLink
import dev.carlospeter.phoneuse.core.Decision
import dev.carlospeter.phoneuse.core.Job
import dev.carlospeter.phoneuse.core.Json
import dev.carlospeter.phoneuse.core.Output
import dev.carlospeter.phoneuse.core.Param
import dev.carlospeter.phoneuse.core.Redact
import dev.carlospeter.phoneuse.core.Secrets
import dev.carlospeter.phoneuse.core.ShellPolicy
import dev.carlospeter.phoneuse.core.Tool
import dev.carlospeter.phoneuse.core.ToolException
import dev.carlospeter.phoneuse.core.Type
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

private const val ENVIRONMENT = "android_adb_shell (uid 2000, not root), over this phone's Wireless debugging"
/** How long a call waits before it hands back the job number instead. */
private const val FOREGROUND_SECONDS = 45L

/** Reads what the shell offers. It changes nothing, so it is not asked about. */
private const val PROBE = "echo sdk=\$(getprop ro.build.version.sdk); echo release=\$(getprop ro.build.version.release); " +
    "echo arch=\$(uname -m); echo kernel=\$(uname -r); echo shell=\$SHELL; echo path=\$PATH; id; " +
    "toybox --version 2>&1; busybox 2>&1 | head -1; echo commands:; toybox 2>/dev/null"

private val verifications = ConcurrentHashMap<Job, Map<String, Any?>>()

internal fun DeviceTools.shellStatus(): String = when {
    !app.config.fullControl -> "needs Full control"
    !app.config.adbShell -> "free shell commands are switched off by the owner"
    else -> adbStatus()
}

private fun time(millis: Long): String? = if (millis == 0L) null else
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))

private fun report(job: Job, offset: Long): Output {
    val (stdout, next) = job.stdout.read(offset)
    // The end of a long error stream is what says what went wrong.
    val stderr = job.stderr.read(maxOf(0L, job.stderr.total - 8000), 8000).first
    val result = linkedMapOf<String, Any?>(
        "execution_id" to job.id,
        "command_id" to job.hash.take(16),
        "device_id" to "${Build.MANUFACTURER} ${Build.MODEL} (this phone)",
        "execution_status" to job.status.name.lowercase(),
        "stdout" to stdout,
        "stderr" to stderr,
        "next_offset" to next,
        "exit_code" to job.exitCode,
        "duration_ms" to if (job.startedAt == 0L) 0 else (if (job.completedAt == 0L) System.currentTimeMillis() else job.completedAt) - job.startedAt,
        "timed_out" to (job.errorCode == "timeout"),
        "cancelled" to (job.errorCode == "cancelled"),
        "started_at" to time(job.startedAt),
        "completed_at" to time(job.completedAt),
        "execution_environment" to ENVIRONMENT,
        "permission_requirements" to listOf("Full control", "Let the AI use Wireless debugging", "Free shell commands", "owner's approval unless always allowed"),
        "error_code" to job.errorCode,
        "error_message" to job.errorMessage
    )
    verifications[job]?.let { result["verification"] = it }
    if (!job.finished) result["note"] = "Still going. Use op=wait or op=status with job=${job.id} and offset=$next."
    return Output(Json.write(result), isError = job.finished && job.errorCode != null)
}

/** Approval for one command. The global "ask before risky actions" switch does not turn these questions off. */
private fun DeviceTools.approveShell(command: String, verify: String) {
    val all = listOf(command, verify).filter { it.isNotEmpty() }
    all.forEach { c -> ShellPolicy.refusal(c)?.let { throw ToolException("refused", it) } }
    val changes = all.any { ShellPolicy.destructive(it) }
    if (app.config.rule("adb-shell") == Decision.NEVER) {
        throw ToolException("never_allowed", "The owner never allows ADB shell commands. Do not try another way; tell the user.")
    }
    // A shell must not be a way round "never delete".
    if (changes && app.config.rule("delete") == Decision.NEVER) {
        throw ToolException("never_allowed", "The owner never allows deleting, and this command may delete. Tell the user.")
    }
    val question = "Run as ADB shell:\n$command" + if (verify.isEmpty()) "" else "\nThen check with:\n$verify"
    ask(
        ScreenService.running.value, question,
        if (changes) "adb-shell-destructive" else "adb-shell",
        if (changes) "ADB shell commands that delete, stop or change things" else "ADB shell commands that look like reading",
        always = true
    )
}

private fun DeviceTools.submit(command: String, verify: String, requestId: String, seconds: Int): Job {
    val config = app.config
    val job = app.jobs.submit("adb_shell", command, requestId, seconds) { job ->
        config.log("Shell #${job.id}: ${Redact.text(command).take(150)}")
        try {
            val code = AdbLink.exec(context, command, seconds, job.stdout::append, job.stderr::append, job::onCancel)
            if (code == 0 && verify.isNotEmpty()) {
                val check = dev.carlospeter.phoneuse.core.BoundedLog(2000, 2000)
                val status = AdbLink.exec(context, verify, 30, check::append, check::append, job::onCancel)
                verifications[job] = mapOf("command" to verify, "exit_code" to status, "output" to check.read(0, 4000).first)
            }
            code
        } finally {
            config.log("Shell #${job.id} ended")
        }
    }
    verifications.keys.retainAll(app.jobs.list().toSet())
    return job
}

internal fun DeviceTools.shellTools(): List<Tool> = listOf(
    Tool("shell", "Run any command in Android's ADB shell (not root) through Wireless debugging, for what no other action does. " +
        "op=run returns structured results with stdout, stderr and exit_code; long work: background=true, then op=status, wait or cancel. " +
        "op=wait with offset returns as soon as there is new output, so call it again with next_offset to follow a command. " +
        "Commands can be chained with ; && |. op=environment shows which tools this phone's shell has (usually toybox, not GNU). " +
        "Touch injection (input) and the screen lock are refused. The owner switches this on and approves commands.",
        listOf(
            Param("op", Type.STRING, "What to do", choices = listOf("run", "status", "wait", "cancel", "list", "environment")),
            Param("command", Type.STRING, "Shell command"),
            Param("seconds", Type.INTEGER, "Time limit; for shell up to 600 (default 30)"),
            Param("background", Type.BOOLEAN, "Start and return a job number"),
            Param("job", Type.INTEGER, "Job number"),
            Param("offset", Type.INTEGER, "Read stdout from this position (next_offset of the last reply)"),
            Param("request_id", Type.STRING, "Any unique text; repeating it returns the first run instead of running again"),
            Param("verify", Type.STRING, "A second command run after success, to check the result")
        ), timeoutSeconds = 100) { a ->
        paused()
        val op = a.string("op").ifEmpty { "run" }
        val offset = (a.int("offset") ?: 0).toLong()
        fun existing() = app.jobs.get(a.int("job") ?: throw ToolException("bad_arguments", "Give job"))
            ?: throw ToolException("not_found", "No such job. Only the latest ones are kept.")
        /** Saved output may hold private data, so it is only handed out while the owner still allows the shell. */
        fun permitted() {
            full()
            if (!app.config.adbShell) throw ToolException("shell_off", "The owner has switched off free shell commands.")
        }
        fun ready() {
            full()
            if (!app.config.adbShell) throw ToolException("shell_off", "The owner has not switched on free shell commands (Settings, Wireless debugging).")
            if (!adbReady()) throw ToolException("adb_unavailable", "Wireless debugging is ${adbStatus()}.")
        }
        when (op) {
            "list" -> permitted().let { Output(Json.write(app.jobs.list().map {
                mapOf("job" to it.id, "status" to it.status.name.lowercase(), "command" to Redact.text(it.command).take(120), "created_at" to time(it.createdAt))
            })) }
            "status" -> { permitted(); report(existing(), offset) }
            "wait" -> existing().let {
                permitted()
                if (a.int("offset") == null) it.await(FOREGROUND_SECONDS) else it.awaitOutput(offset, FOREGROUND_SECONDS)
                // It may have been switched off while this waited.
                permitted()
                report(it, offset)
            }
            "cancel" -> existing().let {
                app.jobs.cancel(it.id)
                it.await(10)
                // Stopping is always allowed; reading what it printed is not.
                if (app.config.fullControl && app.config.adbShell) report(it, offset)
                else Output(Json.write(mapOf("execution_id" to it.id, "execution_status" to it.status.name.lowercase())))
            }
            "environment" -> {
                ready()
                val job = submit(PROBE, "", "", 30)
                job.await(FOREGROUND_SECONDS)
                report(job, offset)
            }
            else -> {
                ready()
                if (Lock.locked(context)) throw ToolException("device_locked", "The phone is locked. Shell commands wait for the owner to unlock it.")
                val command = a.string("command")
                val verify = a.string("verify")
                if (command.length + verify.length > ShellPolicy.MAX_LENGTH) throw ToolException("bad_arguments", "command and verify together are limited to ${ShellPolicy.MAX_LENGTH} characters")
                val requestId = a.string("request_id")
                // A retry of a request that already ran is answered without asking or running again.
                val earlier = app.jobs.list().firstOrNull { requestId.isNotEmpty() && it.requestId == requestId && it.isFor(command) }
                val job = earlier ?: run {
                    if (requestId.isNotEmpty() && app.jobs.list().none { it.requestId == requestId }) app.jobs.checkNotSpent(requestId)
                    approveShell(command, verify)
                    submit(command, verify, requestId, (a.int("seconds") ?: 30).coerceIn(1, 600))
                }
                if (!a.flag("background")) try {
                    job.await(FOREGROUND_SECONDS)
                } catch (e: InterruptedException) {
                    // The client cancelled this call, so the command it started stops too.
                    if (earlier == null) app.jobs.cancel(job.id)
                    throw e
                }
                report(job, offset)
            }
        }
    }
)
