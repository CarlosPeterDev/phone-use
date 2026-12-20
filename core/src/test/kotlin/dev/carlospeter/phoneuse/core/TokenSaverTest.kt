package dev.carlospeter.phoneuse.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNull
import kotlin.test.assertNotNull

class TokenSaverTest {
    private fun results(n: Int, text: String) = Message.Results(listOf(ToolResult("c$n", "get_screen", text)))
    private fun reply(n: Int) = Message.Assistant("", listOf(ToolCall("c$n", "get_screen", emptyMap())))

    @Test fun newestMessagesStayWholeAndOlderResultsShrink() {
        val big = "line one\n" + "x".repeat(5000)
        val history = buildList<Message> {
            add(Message.User("do it"))
            for (n in 1..6) { add(reply(n)); add(results(n, big)) }
        }
        val out = TokenSaver.compact(history)
        assertEquals(history.size, out.size)
        assertEquals(history.takeLast(TokenSaver.KEEP_RECENT), out.takeLast(TokenSaver.KEEP_RECENT))
        val old = out[2] as Message.Results
        assertTrue(old.results[0].text.length < 400)
        assertTrue(old.results[0].text.startsWith("line one"))
        // The calls keep their ids, so providers still see matching pairs.
        assertEquals("c1", old.results[0].callId)
        assertEquals(history[0], out[0])
    }

    @Test fun oneResultIsNeverHuge() {
        val out = TokenSaver.cap("a".repeat(50_000))
        assertTrue(out.length < TokenSaver.MAX_RESULT + 200)
        assertEquals("short", TokenSaver.cap("short"))
    }

    @Test fun decorationIsDroppedButEveryControlThatCanBeUsedStays() {
        val els = (1..300).map { Element(it, if (it % 3 == 0) "" else "t$it", "text", 0, 0, 10, 10, clickable = it % 50 == 0) }
        val out = TokenSaver.relevant(els)
        assertTrue(out.size <= TokenSaver.MAX_CONTROLS)
        assertTrue(out.none { it.label.isBlank() && !it.clickable })
        assertTrue(els.filter { it.clickable }.all { it in out })
    }
}

class ProvidersFlowTest {
    private fun p(id: String, keys: Int = 1, vararg models: String) =
        ProviderConfig(id, ProviderKind.OPENAI, id, "https://$id.example/v1", true, models.map { ModelConfig(it) }.ifEmpty { listOf(ModelConfig("m")) }, keys = keys)
    private fun free() = FreeModels.builtIn.first { it.id == "free-ovh" }
    private val need = Need(false, tier = Tier.STRONG)

    @Test fun everyKeyOfAProviderIsATurnToTry() {
        val ids = ModelSelector.candidates(ModelPrefs(listOf(p("a", 3), p("b", 1))), need).map { it.slot }
        assertEquals(listOf("a|m|0", "a|m|1", "a|m|2", "b|m|0"), ids)
    }

    @Test fun theFlowDecidesTheOrder() {
        val prefs = ModelPrefs(listOf(p("a", 2, "x", "y"), p("b")), flow = listOf(FlowNode("b", "m"), FlowNode("a", "y", key = 1), FlowNode("a", "x", enabled = false)))
        assertEquals(listOf("b|m|0", "a|y|1"), ModelSelector.candidates(prefs, need).map { it.slot })
    }

    @Test fun freeModelsComeLastAndOnlyWhenAllowed() {
        val base = ModelPrefs(listOf(p("a")), free = listOf(free()))
        assertTrue(ModelSelector.candidates(base, need).none { it.provider.keyless })
        val on = ModelSelector.candidates(base.copy(useFree = true), need)
        assertEquals("a", on.first().provider.id)
        assertTrue(on.size > 10)
        assertTrue(on.drop(1).all { it.provider.keyless })
        // Never once private material was read or captured.
        assertTrue(ModelSelector.candidates(base.copy(useFree = true), need.copy(anonymousOk = false)).all { !it.provider.keyless })
        // Without any key at all, the free models are the whole chain.
        assertTrue(ModelSelector.candidates(ModelPrefs(free = listOf(free()), useFree = true), need).isNotEmpty())
    }

    @Test fun addressesMustBeHttpsExceptThisPhone() {
        assertNull(Urls.checkBase("https://api.example.com/v1"))
        assertNull(Urls.checkBase("http://localhost:11434/v1"))
        for (bad in listOf("http://api.example.com/v1", "ftp://x.com", "https://user:pw@x.com/v1", "https://x.com/v1?key=1", "not a url", "javascript:alert(1)", "https://"))
            assertNotNull(Urls.checkBase(bad), bad)
    }

    @Test fun theOnlineListIsCheckedBeforeUse() {
        val json = Json.write(mapOf(
            "updated" to "2026-12-19",
            "providers" to listOf(
                mapOf("id" to "ok", "name" to "Good", "baseUrl" to "https://good.example/v1", "key" to "unused", "models" to listOf(mapOf("id" to "m1", "tools" to true), mapOf("id" to "bad id"))),
                mapOf("id" to "http", "name" to "Plain", "baseUrl" to "http://plain.example/v1"),
                mapOf("id" to "steal", "name" to "Key", "baseUrl" to "https://k.example/v1", "key" to "sk-live-1234567890abcdef1234567890")
            ),
            "local" to listOf(mapOf("id" to "x", "name" to "X", "url" to "https://evil.example/a.bin", "file" to "a.bin"))
        ))
        val r = FreeList.parse(json)
        assertEquals(listOf("free-ok", "free-steal"), r.providers.map { it.id })
        assertEquals(listOf("m1"), r.providers[0].models.map { it.id })
        assertEquals("unused", r.providers[0].anonKey)
        assertEquals("", r.providers[1].anonKey)
        assertEquals(1, r.skipped.size)
        assertTrue(r.local.isEmpty())
        assertTrue(r.providers.all { it.keyless && it.logsPrompts })
    }

    @Test fun theRecommendationMatchesThePhone() {
        fun advice(ram: Long, free: Long = 20_000) = LocalModels.recommend(DeviceProfile(ram, free, 8, 34))
        assertTrue(advice(4_000) is LocalModels.Advice.Online)
        assertEquals("gemma-4-e2b", (advice(6_000) as LocalModels.Advice.Suggest).model.id)
        assertEquals("gemma-4-e4b", (advice(16_000) as LocalModels.Advice.Suggest).model.id)
        assertTrue(advice(16_000, free = 1_000) is LocalModels.Advice.Online)
    }

    @Test fun rateLimitedModelsAreSkippedForAWhileAndTheNextKeyIsUsed() {
        val script = Script(HttpResult(429, "{}"), HttpResult(200, "{\"choices\":[{\"message\":{\"content\":\"hi\"}}]}"))
        val used = mutableListOf<Int>()
        val store = TaskStore(tempDir())
        val fixture = Fixture()
        val agent = Agent(store, { prov, i -> used += i; LlmClient(prov, "k$i", script) }, FakeDevice(), fixture.manager, FakeSystem(), FakeUser(),
            { ModelPrefs(listOf(p("a", 2))) }, { PermissionSettings() }, "own", settleMs = 0)
        val task = kotlinx.coroutines.runBlocking { agent.run(store.save(Task.create("hello", Mode.REAL, 1))) }
        assertEquals(Status.COMPLETED, task.status)
        assertEquals(listOf(0, 1), used)
    }
}

class MoreToolsTest {
    private fun run(vararg replies: Any, web: Transport? = null): Pair<Task, FakeDevice> {
        val script = Script(*replies)
        val device = FakeDevice()
        val store = TaskStore(tempDir())
        val agent = Agent(store, { p, _ -> LlmClient(p, "k", script) }, device, Fixture().manager, FakeSystem(), FakeUser(),
            { ModelPrefs(listOf(ProviderConfig("a", ProviderKind.OPENAI, "a", "https://a.example/v1", true, listOf(ModelConfig("m"))))) },
            { PermissionSettings(Profile.AUTONOMOUS) }, "own", settleMs = 0, web = web, phoneInfo = { "Battery 80%" })
        val task = kotlinx.coroutines.runBlocking { agent.run(store.save(Task.create("go", Mode.REAL, 1))) }
        return task to device
    }

    @Test fun tapTextTapsTheOneControlThatMatches() {
        val (task, device) = run(openAiCall("tap_text", mapOf("text" to "inbox")), finish())
        assertEquals(Status.COMPLETED, task.status)
        assertEquals(listOf("tap 250,250"), device.did.filter { it.startsWith("tap") })
    }

    @Test fun findOnScreenAnswersWithoutTheWholeScreen() {
        val (task, _) = run(openAiCall("find_on_screen", mapOf("text" to "Send")), finish())
        assertEquals(Status.COMPLETED, task.status)
    }

    @Test fun addressesForFetchUrlMustBePublicHttps() {
        assertNull(WebPages.check("https://example.com/page"))
        for (bad in listOf("http://example.com", "https://localhost/x", "https://192.168.1.1/", "https://10.0.0.1", "https://printer.local/", "https://u:p@example.com", "https://intranet/"))
            assertNotNull(WebPages.check(bad), bad)
        val text = WebPages.text("<html><head><title>t</title></head><body><script>alert(1)</script><p>Hello &amp; welcome</p></body></html>")
        assertEquals("Hello & welcome", text)
        assertTrue(WebPages.text("a ".repeat(10_000)).length < 6100)
    }

    @Test fun fetchingAPageAsksFirstEvenWhenAutonomous() {
        val script = Script(HttpResult(200, "<p>weather ok</p>"))
        val user = FakeUser(yes = false)
        val store = TaskStore(tempDir())
        val llm = Script(openAiCall("fetch_url", mapOf("url" to "https://example.com/a")), finish())
        val agent = Agent(store, { p, _ -> LlmClient(p, "k", llm) }, FakeDevice(), Fixture().manager, FakeSystem(), user,
            { ModelPrefs(listOf(ProviderConfig("a", ProviderKind.OPENAI, "a", "https://a.example/v1", true, listOf(ModelConfig("m"))))) },
            { PermissionSettings(Profile.AUTONOMOUS) }, "own", settleMs = 0, web = script)
        kotlinx.coroutines.runBlocking { agent.run(store.save(Task.create("go", Mode.REAL, 1))) }
        assertTrue(user.asked.isNotEmpty())
    }
}


class FreeExampleTest {
    @Test
    fun invisibleCharactersAroundTheListAreIgnored() {
        val body = "{\"version\":1,\"providers\":[],\"local\":[]}"
        for (wrapped in listOf("\uFEFF$body", "$body\u200B", "$body\u00A0\n", "\u200B$body\u0000"))
            assertEquals(0, FreeList.parse(wrapped).providers.size)
    }

    @Test
    fun trailingTextErrorSaysWhere() {
        val e = runCatching { Json.parse("{\"a\":1}xyz") }.exceptionOrNull()
        assertTrue(e?.message?.contains("character 7") == true)
    }

    @Test
    fun exampleFileParses() {
        val f = listOf("../docs/free-models.example.json", "../../docs/free-models.example.json", "docs/free-models.example.json")
            .map { java.io.File(it) }.firstOrNull { it.exists() } ?: return
        val r = FreeList.parse(f.readText())
        assertEquals(1, r.providers.size)
        assertTrue(r.skipped.isEmpty())
    }
}

class OnDevicePromptTest {
    private val req = """{"model":"m","messages":[{"role":"system","content":"Be careful."},{"role":"user","content":"Open settings"},
      {"role":"assistant","content":"","tool_calls":[{"id":"1","type":"function","function":{"name":"read_screen","arguments":"{}"}}]},
      {"role":"tool","tool_call_id":"1","content":"Home screen"}],
      "tools":[{"type":"function","function":{"name":"open_app","description":"Open an app","parameters":{"type":"object","properties":{"name":{"type":"string"}}}}}]}"""

    @Test fun promptListsToolsAndHistory() {
        val p = OnDevicePrompt.prepare(req)
        assertTrue(p.system.contains("open_app(name)"))
        assertTrue(p.user.contains("USER: Open settings") && p.user.contains("TOOL RESULT: Home screen"))
    }

    @Test fun readsToolCallEvenInsideFencesAndChatter() {
        val out = OnDevicePrompt.toResponse("Sure!\n```json\n{\"tool\":\"open_app\",\"args\":{\"name\":\"Settings {x}\"}}\n```", setOf("open_app"), 10, 5)
        val call = Json.obj(out)["choices"].asList().first().asMap()["message"].asMap()["tool_calls"].asList().first().asMap()["function"].asMap()
        assertEquals("open_app", call.str("name"))
        assertEquals("Settings {x}", Json.obj(call.str("arguments")).str("name"))
    }

    @Test fun unknownToolOrGarbageBecomesPlainText() {
        val bad = Json.obj(OnDevicePrompt.toResponse("{\"tool\":\"rm_rf\",\"args\":{}}", setOf("open_app"), 1, 1))["choices"].asList().first().asMap()["message"].asMap()
        assertTrue(bad["tool_calls"] == null)
        val junk = Json.obj(OnDevicePrompt.toResponse("I do not know", setOf("open_app"), 1, 1))["choices"].asList().first().asMap()["message"].asMap()
        assertEquals("I do not know", junk.str("content"))
    }
}
