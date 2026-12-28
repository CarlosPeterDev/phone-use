package dev.carlospeter.phoneuse

import android.content.Context
import android.system.Os
import android.system.OsConstants
import dev.carlospeter.phoneuse.core.ToolException
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * A small Alpine Linux inside the app, run with proot (no root). The phone's shared storage appears at
 * /sdcard, and the `phone` command calls back into Phone Use so scripts can drive the screen.
 */
class Linux(private val context: Context, private val port: () -> Int, private val token: String) {
    private val native = File(context.applicationInfo.nativeLibraryDir)
    private val root = File(context.filesDir, "linux")
    private data class Job(val process: Process, val log: File, val pidFile: File)
    private val jobs = ConcurrentHashMap<Int, Job>()
    private val nextJob = AtomicInteger(1)

    init {
        // Logs of jobs from earlier sessions can no longer be read by anyone, so they only take up space.
        context.cacheDir.listFiles()?.filter { Regex("(job-\\d+\\.(log|pid)|run.*\\.pid)").matches(it.name) }?.forEach { it.delete() }
    }

    @Synchronized
    private fun prepare() {
        val archive = File(native, "libalpine.so")
        if (!File(native, "libproot.so").canExecute() || !archive.exists()) {
            throw ToolException("unsupported", "This build has no Linux system for this processor")
        }
        // The library folder moves on every update, so the link is made again each time.
        val libs = File(context.filesDir, "linux-lib").apply { mkdirs() }
        val talloc = File(libs, "libtalloc.so.2")
        talloc.delete()
        Os.symlink(File(native, "libtalloc.so").path, talloc.path)
        val ready = File(root, ".ready")
        if (!ready.exists()) {
            root.mkdirs()
            val tar = ProcessBuilder("/system/bin/tar", "-xzf", archive.path, "-C", root.path).redirectErrorStream(true).start()
            val output = tar.inputStream.bufferedReader().readText()
            if (tar.waitFor() != 0 && !File(root, "bin/busybox").exists()) {
                throw ToolException("failed", "Could not unpack Linux: ${output.take(200)}")
            }
            File(root, "etc/resolv.conf").writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
            ready.writeText("ok")
        }
        val helper = File(root, "usr/local/bin/phone")
        helper.parentFile?.mkdirs()
        helper.writeText(HELPER)
        Os.chmod(helper.path, 0x1ED) // 0755
    }

    /** Ends a command for certain. Android's Process.destroy does not always stop proot, SIGKILL does. */
    private fun kill(process: Process, pidFile: File) {
        if (process.isAlive) runCatching { Os.kill(pidFile.readText().trim().toInt(), OsConstants.SIGKILL) }
        process.destroyForcibly().waitFor(5, TimeUnit.SECONDS)
    }

    /** [pidFile] receives the process id, which Java does not give on Android. */
    private fun launch(command: String, pidFile: File): ProcessBuilder {
        prepare()
        val args = mutableListOf(
            File(native, "libproot.so").path, "--kill-on-exit", "--link2symlink", "-0", "-r", root.path,
            "-b", "/dev", "-b", "/proc", "-b", "/sys"
        )
        // Only shared storage is shared in; the app's own private files are not.
        if (File("/sdcard").canRead()) args += listOf("-b", "/sdcard", "-b", "/storage")
        args += listOf("-w", "/root", "/bin/sh", "-c", command)
        val script = "echo $$ > \"\$0\"; exec \"\$@\""
        val builder = ProcessBuilder(listOf("/system/bin/sh", "-c", script, pidFile.path) + args).redirectErrorStream(true)
        builder.environment().apply {
            clear()
            put("PROOT_LOADER", File(native, "libproot_loader.so").path)
            put("PROOT_TMP_DIR", context.cacheDir.path)
            put("LD_LIBRARY_PATH", "${File(context.filesDir, "linux-lib").path}:${native.path}")
            put("HOME", "/root")
            put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin")
            put("TERM", "dumb")
            put("PHONE_PORT", port().toString())
            put("PHONE_TOKEN", token)
        }
        return builder
    }

    /** Runs a command and waits for it. Long output keeps its start and end. */
    fun run(command: String, seconds: Int): Pair<Int, String> {
        val pidFile = File.createTempFile("run", ".pid", context.cacheDir)
        val process = launch(command, pidFile).start()
        val head = StringBuilder()
        val tail = StringBuilder()
        val reader = thread(isDaemon = true) {
            runCatching {
                val buffer = CharArray(4096)
                val input = process.inputStream.reader()
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    synchronized(head) {
                        val room = minOf(n, 20_000 - head.length)
                        head.append(buffer, 0, room)
                        tail.append(buffer, room, n - room)
                        if (tail.length > 40_000) tail.delete(0, tail.length - 30_000)
                    }
                }
            }
        }
        try {
            if (!process.waitFor(seconds.toLong(), TimeUnit.SECONDS)) {
                throw ToolException("timeout", "Still running after $seconds s. Use background=true for long work.")
            }
            reader.join(3000)
            return synchronized(head) { process.exitValue() to (head.toString() + if (tail.isNotEmpty()) "\n…\n$tail" else "") }
        } finally {
            kill(process, pidFile)
            pidFile.delete()
        }
    }

    fun start(command: String): Int {
        if (jobs.values.count { it.process.isAlive } >= 5) throw ToolException("busy", "Five background jobs are already running")
        val id = nextJob.getAndIncrement()
        val log = File(context.cacheDir, "job-$id.log")
        val pidFile = File(context.cacheDir, "job-$id.pid")
        jobs[id] = Job(launch(command, pidFile).redirectOutput(log).start(), log, pidFile)
        return id
    }

    fun job(id: Int, stop: Boolean): String {
        val (process, log, pidFile) = jobs[id] ?: throw ToolException("not_found", "No job $id in this session")
        if (stop) kill(process, pidFile)
        val text = if (!log.exists()) "" else java.io.RandomAccessFile(log, "r").use {
            it.seek(maxOf(0, it.length() - 20_000))
            ByteArray((it.length() - it.filePointer).toInt()).also(it::readFully).let(::String)
        }
        return "Job $id ${if (process.isAlive) "running" else "ended"}.\n$text"
    }

    fun stopAll() = jobs.values.forEach { kill(it.process, it.pidFile) }

    private companion object {
        val HELPER = """
            #!/bin/sh
            # Control the phone from Linux. Example: phone '{"action":"get_screen"}'
            exec wget -qO- --header "Authorization: Bearer ${'$'}PHONE_TOKEN" --header "Content-Type: application/json" \
              --post-data "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"phone\",\"arguments\":${'$'}1}}" \
              "http://127.0.0.1:${'$'}PHONE_PORT/mcp"
        """.trimIndent() + "\n"
    }
}
