import dev.carlospeter.phoneuse.core.*
import dev.carlospeter.phoneuse.core.Markdown.Block
import dev.carlospeter.phoneuse.core.BackStack

/** Updates, release descriptions, approval rules, the task plan and the debugging commands. */
fun features(check: (Boolean, String) -> Unit) {
    fun release(tag: String, extra: String = "", body: String = "") =
        """{"tag_name":"$tag","body":"$body"$extra,"published_at":"2027-01-02T03:04:05Z",""" +
            """"assets":[{"name":"a.apk","browser_download_url":"https://github.com/o/r/releases/download/$tag/a.apk"}]}"""
    fun newest(vararg releases: String, current: String = "2.0.0") = Updates.parseList("[${releases.joinToString(",")}]", "o/r", current)

    check(newest(release("v2.0.0"), release("v1.9.0")) == null, "no update available")
    check(newest(release("v2.1.0"))?.published == "2027-01-02T03:04:05Z", "release date")
    check(newest(release("v3.0.0", ""","draft":true"""), release("v2.1.0"))?.tag == "v2.1.0", "draft ignored")
    check(newest(release("v3.0.0", ""","prerelease":true"""), release("v2.1.0"))?.tag == "v2.1.0", "prerelease ignored in a list")
    check(newest(release("v2.4.0"), current = "2.4.0-beta.1")?.tag == "v2.4.0", "a beta is offered its stable release")
    check(newest(release("v2.1.0"))?.notes == "", "empty description stays empty")
    val update = newest(release("v2.1.0"))!!
    check(Updates.shouldPrompt(update, null), "a new release interrupts")
    check(!Updates.shouldPrompt(update, "v2.1.0"), "a dismissed release does not")
    check(Updates.shouldPrompt(newest(release("v2.2.0"))!!, "v2.1.0"), "a newer release interrupts again")
    check(Updates.parseList("{\"message\":\"API rate limit exceeded\"}", "o/r", "2.0.0") == null, "an error reply is not an update")

    val blocks = Markdown.parse(
        "## What's New\n\nA **bold** and *italic* word, `code`, [a link](https://example.com).\n" +
            "- one\n  - nested\n1. first\n\n```\n**not bold**\n```\n![shot](https://example.com/a.png)\n" +
            "<img width=\"300\" alt=\"two\" src=\"https://github.com/user-attachments/assets/x\" />\n## Bug Fixes\nsnake_case_name stays\n![bad](http://example.com/a.png)"
    )
    check(blocks.filterIsInstance<Block.Heading>().map { it.spans.first().text } == listOf("What's New", "Bug Fixes"), "headings and sections")
    val words = (blocks[1] as Block.Paragraph).spans
    check(words.any { it.bold && it.text == "bold" } && words.any { it.italic && it.text == "italic" }, "bold and italic")
    check(words.any { it.code && it.text == "code" } && words.any { it.link == "https://example.com" }, "code and link")
    val items = blocks.filterIsInstance<Block.Item>()
    check(items.map { it.depth } == listOf(0, 1, 0) && items.last().number == 1, "lists")
    check(blocks.filterIsInstance<Block.Code>().single().text == "**not bold**", "code block is literal")
    check(blocks.filterIsInstance<Block.Image>().map { it.url } ==
        listOf("https://example.com/a.png", "https://github.com/user-attachments/assets/x"), "images, https only")
    check(Markdown.inline("snake_case_name").single().let { !it.italic && it.text == "snake_case_name" }, "underscores inside words")
    check(Markdown.inline("[x](javascript:alert(1))").none { it.link != null }, "unsafe links are not links")
    check(Markdown.parse("What's new:\nFixed things").size == 2, "a label line stands alone")
    check(Markdown.parse("").isEmpty(), "empty description")

    check(Rules.decide(null, askFirst = true) == Decision.ASK, "asks by default")
    check(Rules.decide(null, askFirst = false) == Decision.ALLOW, "asking switched off")
    check(Rules.decide(Decision.NEVER, askFirst = false) == Decision.NEVER, "never stays never")
    check(Rules.decide(Decision.ASK, askFirst = false) == Decision.ASK, "an explicit ask stays")
    check(Rules.decide(null, askFirst = false, fallback = Decision.ALLOW) == Decision.ALLOW, "allow by default")

    val plan = TaskContext()
    check(plan.describe().isEmpty(), "no plan")
    plan.update("Find the dark mode setting", "Opened Settings", "Open Display; Switch it on", "", false)
    plan.update("", "Opened Display", "Switch it on", "Scrolling was needed", false)
    check("Done: Opened Settings; Opened Display" in plan.describe() && "Remaining: Switch it on" in plan.describe(), "plan is kept")
    plan.update("Another goal", "", "", "", false)
    check(plan.describe() == "Goal: Another goal", "a new goal starts over")

    check(AdbCommands.read(AdbCommands.Read.LIST, "/storage/emulated/0/Android/data") == "ls -lA '/sdcard/Android/data'", "fixed adb command")
    check(runCatching { AdbCommands.read(AdbCommands.Read.LIST, "/data/data/x") }.isFailure, "private data is out of reach")
    check("'\\''" in AdbCommands.read(AdbCommands.Read.LIST, "/sdcard/it's; reboot"), "quoting")
    check(runCatching { AdbCommands.change(AdbCommands.Change.DELETE, "/sdcard/Download", "") }.isFailure, "top folders cannot be deleted")

    val tabs = setOf("home", "activity", "settings")
    var pages = listOf(BackStack.HOME)
    for (p in listOf("settings", "help", "guide:wireless", "adb")) pages = BackStack.open(pages, p, tabs)
    check(pages == listOf("home", "settings", "help", "guide:wireless", "adb"), "pages stack up")
    check(BackStack.tab(pages, tabs) == "settings" && BackStack.back(pages).last() == "guide:wireless", "Back returns to the previous page")
    check(BackStack.open(pages, "help", tabs).last() == "help" && BackStack.open(pages, "help", tabs).size == 3, "an open page is returned to")
    check(BackStack.open(pages, "activity", tabs) == listOf("home", "activity") && BackStack.back(listOf("home")) == listOf("home"), "tabs start afresh")
}
