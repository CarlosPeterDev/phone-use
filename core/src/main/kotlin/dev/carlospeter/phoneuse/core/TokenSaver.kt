package dev.carlospeter.phoneuse.core

/**
 * Keeps requests small without losing what the model needs.
 * The newest few messages go through whole; older results shrink to their first lines.
 * Nothing is removed from the saved task, only from what is sent.
 */
object TokenSaver {
    /** Messages at the end of the history that are sent unchanged. */
    const val KEEP_RECENT = 4
    const val OLD_RESULT = 220
    const val OLD_ERROR = 320
    const val MAX_RESULT = 7000
    const val MAX_CONTROLS = 120

    fun compact(history: List<Message>): List<Message> {
        if (history.size <= KEEP_RECENT + 1) return history
        val cut = history.size - KEEP_RECENT
        return history.mapIndexed { n, m ->
            if (n == 0 || n >= cut || m !is Message.Results) m
            else m.copy(results = m.results.map { it.copy(text = shrink(it.text, it.isError)) }, images = emptyList())
        }
    }

    private fun shrink(text: String, error: Boolean): String {
        val limit = if (error) OLD_ERROR else OLD_RESULT
        val flat = text.replace(Regex("</?untrusted_content>\\n?"), "").trim()
        val firstLines = flat.lineSequence().filter { it.isNotBlank() }.take(3).joinToString(" | ")
        return if (firstLines.length <= limit && flat.length <= limit) flat
        else firstLines.take(limit) + " … (shortened; read again if needed)"
    }

    /** One result is never allowed to be huge. */
    fun cap(text: String): String =
        if (text.length <= MAX_RESULT) text
        else text.take(MAX_RESULT) + "\n… ${text.length - MAX_RESULT} more characters cut to save tokens. Ask for less, or a narrower path."

    /** Drops labelless, untouchable decoration; interactive controls always stay. */
    fun relevant(elements: List<Element>): List<Element> {
        val useful = elements.filter { it.label.isNotBlank() || it.clickable || it.editable || it.scrollable }
        if (useful.size <= MAX_CONTROLS) return useful
        // Keep every control that can be used first, then fill with text, in screen order.
        val interactive = useful.filter { it.clickable || it.editable || it.scrollable }
        val room = (MAX_CONTROLS - interactive.size).coerceAtLeast(0)
        val keepText = useful.filter { !(it.clickable || it.editable || it.scrollable) }.take(room).toSet()
        return useful.filter { it in keepText || it.clickable || it.editable || it.scrollable }.take(MAX_CONTROLS)
    }
}
