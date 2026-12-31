package dev.carlospeter.phoneuse.core

/** Judgements about what is on screen that need no Android types, so they are tested on a computer. */
object ScreenText {
    /**
     * The words to ask the owner about for a press on one spot. [here] lists what is there, smallest first, as words
     * and whether it can be pressed: a plain text hands the press to the control around it, so both are looked at.
     */
    fun pressedName(here: List<Pair<String, Boolean>>, risky: (String) -> Boolean): String {
        val names = listOfNotNull(here.firstOrNull()?.first, here.firstOrNull { it.second }?.first)
        return names.firstOrNull(risky) ?: names.firstOrNull().orEmpty()
    }

    /** A view id such as `com.app:id/sendButton_2` as words: "send Button 2". */
    fun idWords(id: String?): String = id.orEmpty().substringAfterLast('/')
        .replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").replace('_', ' ').replace('-', ' ').trim()

    /** Numbers that change by themselves: clock times, percentages, and badge counts. */
    private val volatile = Regex("\\d{1,2}:\\d{2}(:\\d{2})?|\\d{1,3}\\s?%|\\(\\d{1,4}\\+?\\)|\\b\\d{1,4}\\+?(?= (new|unread|messages?|notifications?)\\b)")

    /**
     * Whether a control still says what it said when the client saw it. Only numbers that tick by themselves are
     * ignored: a phone number, an amount or "Item 2" can be all that tells one row of a list from another.
     */
    fun sameControl(seen: String, now: String): Boolean {
        fun core(s: String) = s.replace(volatile, "#").replace(Regex("\\s+"), " ").trim()
        return core(seen) == core(now)
    }

    /**
     * Search boxes and address bars may be submitted without asking. "Address" alone is not enough, because
     * submitting an e-mail or delivery address sends something.
     */
    fun isSearchBox(hint: String?, id: String?, description: String?): Boolean {
        val text = listOf(hint.orEmpty(), idWords(id), description.orEmpty()).joinToString(" ").lowercase()
        return "search" in text || "بحث" in text || Regex("\\b(url|address bar)\\b").containsMatchIn(text)
    }

    /** A touch that moves less than [slop] pixels is a press to Android, whatever it was called. */
    fun isPress(dx: Float, dy: Float, slop: Float): Boolean = dx * dx + dy * dy <= slop * slop

    /** Text for an approval card. A long one shows its start and its end, and says how much is left out. */
    fun preview(text: String, max: Int = 300): String {
        if (text.length <= max) return text
        val head = max * 2 / 3
        val tail = max - head
        return "${text.take(head)}\n… ${text.length - max} characters not shown …\n${text.takeLast(tail)}"
    }

    private val codeWords = Regex("(?i)\\b(otp|code|passcode|pin|verification)\\b|رمز|كود")
    private val digits = Regex("\\d[\\d -]{2,9}\\d")

    fun mentionsCode(text: String): Boolean = codeWords.containsMatchIn(text)

    /**
     * One-time codes are not handed to a cloud AI. [codeAround] says that a text nearby speaks of a code, so
     * digits are hidden even though this text does not say what they are.
     */
    fun hideCodes(text: String, codeAround: Boolean = false): String =
        if (codeAround || mentionsCode(text)) text.replace(digits, "[code hidden]") else text
}
