import dev.carlospeter.phoneuse.core.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch

/** Release-note sections, the shell protocol and policy, jobs, redaction and safe file changes. */
fun engine(check: (Boolean, String) -> Unit) {
    releaseNotes(check)
    fun rel(tag: String, extra: String = "") = """{"tag_name":"$tag"$extra,"assets":[{"name":"a.aab","browser_download_url":"https://github.com/o/r/releases/download/$tag/a.aab"},{"name":"a.apk","browser_download_url":"https://github.com/o/r/releases/download/$tag/a.apk"}]}"""
    val u = Updates.latest(rel("v2.5.0"), "[${rel("v2.6.0")},${rel("v2.5.0")},${rel("v2.4.1")},${rel("v2.4.2", ""","prerelease":true""")}]", "o/r", "2.4.0")
    check(u?.tag == "v2.5.0" && u.skipped.map { it.tag } == listOf("v2.4.1") && u.apkUrl.endsWith(".apk"), "latest decides; only stable releases in between; never the AAB")
    check(Updates.latest(rel("v2.5.0"), null, "o/r", "2.4.0") != null, "works without the list")
    check(Updates.latest(rel("v2.5.0-rc.1"), null, "o/r", "2.4.0") == null, "release candidate ignored")
    shell(check)
    jobs(check)
    recovery(check)
    cancelling(check)
    queued(check)
    limits(check)

    val secrets = Redact.text("Authorization: Bearer abcdefgh12345678 password=hunter2 --token abc123 \"access_token\":\"zzz999\" https://ab-cd.trycloudflare.com/mcp")
    check(listOf("abcdefgh12345678", "hunter2", "abc123", "zzz999", "ab-cd").none { it in secrets }, "secrets are redacted: $secrets")
    check(Redact.text("ls -l /sdcard/Download") == "ls -l /sdcard/Download", "ordinary text is left alone")

    val dir = kotlin.io.path.createTempDirectory("pu").toFile()
    val a = File(dir, "a.txt")
    SafeFiles.write(a, "one"); SafeFiles.write(a, "two")
    check(a.readText() == "two" && dir.list()!!.toList() == listOf("a.txt"), "atomic write replaces and leaves no part file")
    File(dir, "tree/in").mkdirs(); File(dir, "tree/in/ملف é.bin").writeBytes(ByteArray(300_000) { it.toByte() })
    SafeFiles.copy(File(dir, "tree"), File(dir, "copied"))
    check(SafeFiles.sha256(File(dir, "copied/in/ملف é.bin")) == SafeFiles.sha256(File(dir, "tree/in/ملف é.bin")), "folder copy is verified, Unicode names kept")
    check(runCatching { SafeFiles.copy(a, File(dir, "copied")) }.isFailure, "a copy never overwrites")
    dir.deleteRecursively()
}

private fun releaseNotes(check: (Boolean, String) -> Unit) {
    fun p(body: String) = ReleaseSections.parse(body)
    // Words that appear only outside the two sections, or in things that must be dropped, start with "no".
    fun clean(s: ReleaseSections) = !Regex("\\bno[A-Z]\\w*").containsMatchIn(s.whatsNew + s.fixed) &&
        listOf("![", "<img", "|", "```", "](", "shields.io").none { it in s.whatsNew + s.fixed }

    val rich = p(
        "# App noTitle\n[![b](https://img.shields.io/x)](https://noLink)\nnoIntro\n\n## What's New\n- Alpha\n![shot](https://noShot.png)\n<img src=\"noTag\">\n" +
            "| noTable | x |\n|--|--|\n```\nnoCode\n## Fixed\n```\n- [Beta](https://example.com/noUrl)\n### Sub part\n- Gamma\n<!-- noComment\nnoMore -->\n" +
            "## Fixed\n- Delta\n![x](y)\n## Downloads\nnoDownload\n## About\nnoAbout"
    )
    check(rich.whatsNew == "- Alpha\n- Beta\n\n**Sub part**\n- Gamma", "What's New only: ${rich.whatsNew}")
    check(rich.fixed == "- Delta", "Fixed only: ${rich.fixed}")
    check(clean(rich), "nothing unrelated is kept")

    check(p("## Fixed\n- a\n## noOther\nnoText") == ReleaseSections("", "- a"), "missing What's New")
    check(p("## What's New\n- a\n\n---\nnoFooter") == ReleaseSections("- a", ""), "missing Fixed, a rule ends the section")
    check(p("# noTitle\nnoText\n## Fixes and noExtras\n- noX\n## Newsletter\n- noY").isEmpty, "both missing: nothing at all, not the whole body")
    check(p("").isEmpty, "empty body")
    check(p("## What's New\n\n## Fixed\n").isEmpty, "empty sections")
    for (name in listOf("What's New", "What’s New", "New", "New Features", "Features", "what's new in v2.5.0", "✨ What's New")) {
        check(p("## $name\n- a").whatsNew == "- a", "heading $name")
    }
    for (name in listOf("Fixed", "Fixes", "Bug Fixes", "Fixed Issues", "**Fixed**", "Fixed:", "FIXED ##")) {
        check(p("### $name\n- a").fixed == "- a", "heading $name")
    }
    check(p("What's new:\n- a\n\nFixed:\n- b") == ReleaseSections("- a", "- b"), "plain labels of older releases")
    check(p("What's New\n----------\n- a\n\nFixed\n=====\n- b\n\nnoOther\n===\nnoText") == ReleaseSections("- a", "- b"), "underlined headings")
    check(p("noThe fixed: list\n## Not fixed yet\n- noZ").isEmpty, "no substring matching")
    check(p("## Fixed\r\n- a\r\n## noNext\r\nnoText").fixed == "- a", "Windows line ends")
}

private fun packet(id: Int, text: String): ByteArray {
    val data = text.toByteArray()
    return byteArrayOf(id.toByte(), data.size.toByte(), (data.size shr 8).toByte(), (data.size shr 16).toByte(), 0) + data
}

private fun shell(check: (Boolean, String) -> Unit) {
    val out = ByteArrayOutputStream(); val err = ByteArrayOutputStream()
    val stream = packet(1, "hello ") + packet(2, "oops") + packet(1, "x".repeat(70_000)) + packet(3, "\u0007")
    val code = ShellProtocol.read(ByteArrayInputStream(stream), { out.write(it) }, { err.write(it) })
    check(code == 7 && out.size() == 70_006 && err.toString() == "oops", "stdout, stderr and exit code are separate")
    check(ShellProtocol.read(ByteArrayInputStream(packet(1, "half")), {}, {}) == null, "no exit packet means no exit code")
    check(ShellProtocol.read(ByteArrayInputStream(byteArrayOf(1, 9, 0, 0, 0, 1)), {}, {}) == null, "a cut packet is handled")

    for (bad in listOf("input tap 1 2", "ls; input text 1234", "sleep 5 && /system/bin/input keyevent 26", "sh -c 'input tap 1 1'", "nohup input tap 1 1",
        "cmd input tap 1 1", "in\\put tap 1 1", "locksettings clear --old 1", "pm grant dev.carlospeter.phoneuse x", "settings put secure enabled_accessibility_services x", " ", "a".repeat(5000))) {
        check(ShellPolicy.refusal(bad) != null, "refused: ${bad.take(40)}")
    }
    for (fine in listOf("dumpsys input", "getprop ro.build.version.sdk", "ls -l /sdcard | head -3", "grep input /sdcard/a.txt", "pm list packages")) {
        check(ShellPolicy.refusal(fine) == null, "allowed: $fine")
    }
    for (d in listOf("rm -rf /sdcard/x", "ls && rm a", "pm uninstall com.x.y", "settings put global a 1", "reboot", "echo hi > /sdcard/a", "find /sdcard -delete")) {
        check(ShellPolicy.destructive(d), "destructive: $d")
    }
    for (d in listOf("ls /sdcard", "dumpsys battery 2>&1", "cat a 2>/dev/null", "pm list packages", "getprop")) check(!ShellPolicy.destructive(d), "not destructive: $d")

    val log = BoundedLog(10, 20)
    log.append("0123456789".toByteArray()); log.append("a".repeat(100).toByteArray()); log.append("END".toByteArray())
    val (text, next) = log.read()
    check(text.startsWith("0123456789") && text.endsWith("END") && "not kept" in text && next == 113L, "bounded output keeps both ends")
    check(log.read(next).first == "" && log.read(110).first == "END", "reading on from an offset")
}

private fun jobs(check: (Boolean, String) -> Unit) {
    val jobs = Jobs(maxRunning = 2, maxActive = 3, keep = 5)
    val ok = jobs.submit("t", "a", "r1", 5) { it.stdout.append("hi".toByteArray()); 0 }
    check(ok.await(5) && ok.status == JobStatus.SUCCEEDED && ok.stdout.read().first == "hi", "a job succeeds")
    check(jobs.submit("t", "a", "r1", 5) { error("ran twice") } === ok, "a retried request does not run again")
    check(runCatching { jobs.submit("t", "b", "r1", 5) { 0 } }.isFailure, "a request id cannot be reused for another command")
    val bad = jobs.submit("t", "b", null, 5) { 3 }
    check(bad.await(5) && bad.status == JobStatus.FAILED && bad.exitCode == 3 && bad.errorCode == "nonzero_exit", "non-zero exit fails")
    val thrown = jobs.submit("t", "c", null, 5) { throw ToolException("adb_unreachable", "gone") }
    check(thrown.await(5) && thrown.errorCode == "adb_unreachable", "errors keep their code")
    val slow = jobs.submit("t", "d", null, 1) { job -> val l = CountDownLatch(1); job.onCancel { l.countDown() }; l.await(); null }
    check(slow.await(5) && slow.status == JobStatus.TIMED_OUT && slow.errorCode == "timeout", "a job times out and is stopped")
    fun blocked() = jobs.submit("t", "e", null, 30) { job -> val l = CountDownLatch(1); job.onCancel { l.countDown() }; l.await(); null }
    val one = blocked(); val two = blocked(); val queued = blocked()
    Thread.sleep(200)
    check(queued.status == JobStatus.QUEUED, "only two run at once")
    check(runCatching { blocked() }.isFailure, "the queue is bounded")
    jobs.cancelAll()
    check(listOf(one, two, queued).all { it.await(5) && it.status == JobStatus.CANCELLED }, "cancel stops running and queued jobs")
    check(jobs.list().size <= 5, "old jobs are dropped")
}

private fun recovery(check: (Boolean, String) -> Unit) {
    var saved = ""
    val first = Jobs(save = { saved = it })
    val gate = CountDownLatch(1)
    val done = first.submit("t", "echo password=hunter2", "r1", 30) { it.stdout.append("private output".toByteArray()); 0 }
    done.await(5)
    val hanging = first.submit("t", "sleep", "r2", 30) { gate.await(); 0 }
    val later = first.submit("t", "read", null, 30) { job -> job.stdout.append("a".toByteArray()); gate.await(); 0 }
    later.awaitOutput(0, 5)
    check(!later.finished && later.stdout.total == 1L, "new output is handed back before the job ends")
    check("hunter2" !in saved && "private output" !in saved, "the saved record has no secrets or output: $saved")
    val second = Jobs(saved = saved)
    gate.countDown()
    check(second.get(done.id)?.status == JobStatus.SUCCEEDED, "a finished job survives a restart")
    check(second.get(hanging.id)?.status == JobStatus.INTERRUPTED && second.get(hanging.id)!!.finished, "a running job is reported interrupted")
    var ran = false
    check(second.submit("t", "echo password=hunter2", "r1", 30) { ran = true; 0 }.id == done.id && !ran, "a retry after a restart does not run again")
    check(second.submit("t", "new", null, 30) { 0 }.id > later.id, "job numbers are not reused")
    check(Jobs(saved = "rubbish").list().isEmpty(), "a damaged record is ignored")
    check(Paths.segments("a//./b c/ملف") == listOf("a", "b c", "ملف") && runCatching { Paths.segments("a/../../b") }.isFailure, "picked-folder paths cannot climb out")
}

/** A call still waiting for its turn can be cancelled, and then never starts. */
private fun queued(check: (Boolean, String) -> Unit) {
    val first = CountDownLatch(1)
    val release = CountDownLatch(1)
    var secondRan = false
    val tools = listOf(Tool("hold", "Holds.") { first.countDown(); release.await(); Output("ok") }, Tool("next", "Next.") { secondRan = true; Output("ran") })
    var oauth: String? = null
    val mcp = Mcp(tools, OAuth(object : Store { override fun load() = oauth; override fun save(text: String) { oauth = text } }, { null }),
        TaskTracker({ 60 }, {}), { Secrets.sha256("t") }, { null }, "1")
    fun post(body: String) = String(mcp.handle(Request("POST", "/mcp", emptyMap(), mapOf("authorization" to "Bearer t"), body.toByteArray())).body)
    fun call(id: Int, action: String) = post("""{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":{"name":"phone","arguments":{"action":"$action"}}}""")
    val holder = Thread { call(1, "hold") }
    holder.start()
    first.await()
    var answer = ""
    val waiting = Thread { answer = call(2, "next") }
    waiting.start()
    Thread.sleep(500)
    post("""{"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":2}}""")
    release.countDown()
    holder.join(5000); waiting.join(5000)
    check("cancelled" in answer && !secondRan, "a queued call that was cancelled never starts: ${answer.take(120)}")
}

private fun limits(check: (Boolean, String) -> Unit) {
    check(ShellPolicy.destructive("r\\\nm -rf /sdcard/x") && ShellPolicy.destructive("r\\m a"), "a split command name is still a change")
    val text = "aé€😀".repeat(50)
    for ((head, tail) in listOf(4000 to 4000, 7 to 4000)) {
        val log = BoundedLog(head, tail)
        text.toByteArray().forEach { log.append(byteArrayOf(it)) }
        var at = 0L
        val got = StringBuilder()
        while (at < log.total) { val (part, next) = log.read(at, 9); if (next == at) break; got.append(part); at = next }
        check(got.toString() == text, "pages never split a character ($head)")
    }
    for (bad in listOf("cmd lock_settings clear --old 1", "service call lock_settings 1", "eval input tap 1 1", "eval 'input tap 1 1'", "command input tap 1 1", "xargs input tap")) {
        check(ShellPolicy.refusal(bad) != null, "refused: $bad")
    }
    for (change in listOf("mkdir -p /sdcard/new", "touch a", "cp a b", "sed -i s/a/b/ f", "am force-stop x", "echo data >> /sdcard/file", "echo x 2>>log", "echo x &> out")) check(ShellPolicy.destructive(change), "a write is a change: $change")
    for (read in listOf("cat a >>/dev/null", "ls 2>&1", "cat a 2> /dev/null")) check(!ShellPolicy.destructive(read), "not a change: $read")
    var saved = ""
    val jobs = Jobs(keep = 2, save = { saved = it })
    var runs = 0
    fun go(on: Jobs, id: String?) = on.submit("t", "c", id, 30) { runs++; 0 }.also { it.await(5) }
    go(jobs, "first"); repeat(3) { go(jobs, null) }
    check(runs == 4 && jobs.list().none { it.requestId == "first" }, "the old job has left the history")
    check(runCatching { go(jobs, "first") }.isFailure && runs == 4, "a late retry does not run again")
    check(runCatching { go(Jobs(saved = saved), "first") }.isFailure && runs == 4, "nor after a restart")
}

private fun cancelling(check: (Boolean, String) -> Unit) {
    val started = CountDownLatch(1)
    val interrupted = CountDownLatch(1)
    val slow = Tool("slow", "Waits.") {
        started.countDown()
        try { Thread.sleep(15_000) } catch (e: InterruptedException) { interrupted.countDown(); throw e }
        Output("finished")
    }
    val dir = kotlin.io.path.createTempDirectory("mcp").toFile()
    var oauth: String? = null
    val mcp = Mcp(listOf(slow), OAuth(object : Store { override fun load() = oauth; override fun save(text: String) { oauth = text } }, { null }), TaskTracker({ 60 }, {}), { Secrets.sha256("t") }, { null }, "1")
    fun post(body: String) = mcp.handle(Request("POST", "/mcp", emptyMap(), mapOf("authorization" to "Bearer t"), body.toByteArray()))
    var answer = ""
    val call = Thread { answer = String(post("""{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"phone","arguments":{"action":"slow"}}}""").body) }
    call.start()
    started.await()
    post("""{"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":7}}""")
    call.join(5000)
    check("cancelled" in answer && interrupted.count == 0L, "MCP cancellation stops the running call: ${answer.take(160)}")
    dir.deleteRecursively()
}
