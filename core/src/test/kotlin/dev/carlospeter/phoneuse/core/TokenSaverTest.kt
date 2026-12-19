package dev.carlospeter.phoneuse.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
