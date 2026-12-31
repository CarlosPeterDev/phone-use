package dev.carlospeter.phoneuse

import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.carlospeter.phoneuse.core.Args
import dev.carlospeter.phoneuse.core.Output
import dev.carlospeter.phoneuse.core.Match
import dev.carlospeter.phoneuse.core.Matching
import dev.carlospeter.phoneuse.core.Param
import dev.carlospeter.phoneuse.core.ScreenText
import dev.carlospeter.phoneuse.core.Sensitive
import dev.carlospeter.phoneuse.core.Tool
import dev.carlospeter.phoneuse.core.ToolException
import dev.carlospeter.phoneuse.core.Type

/** Actions that change something on screen, so their result says whether anything visibly changed. */
private val ACTS = setOf("tap", "swipe", "type", "key", "press_key", "double_tap", "long_press", "drag_drop", "draw_path",
    "multi_touch", "scroll", "clear_text", "append_text")
// scroll_to is left out of ACTS: its own answer says what was found, and a change report would only be noise.
/** Actions aimed at a position, which are only safe while the app the client last saw is still in front. */
private val BY_POSITION = setOf("tap", "swipe", "double_tap", "long_press", "drag_drop", "draw_path", "multi_touch", "scroll", "scroll_to")
private val ON_VIRTUAL = setOf("open_app", "get_screen", "screenshot", "tap", "swipe", "scroll", "type", "press_key")

/** Actions that use the phone's own screen and have no version for the virtual display. */
private val PHONE_SCREEN_ONLY = setOf("key", "settings", "open_url", "open_file", "install_app", "uninstall_app", "request_access",
    "double_tap", "long_press", "drag_drop", "draw_path", "multi_touch", "clear_text", "append_text", "select_text",
    "get_element_details", "wait_for_element", "wait_for_text", "wait_for_screen_change", "wait_for_app", "open_app_settings",
    "open_notification_shade", "open_quick_settings", "share_content", "scroll_to")

private val display = Param("display", Type.STRING, "phone, or virtual: a second screen the owner is not using. Left out means phone, " +
    "unless the owner chose the virtual screen only",
    choices = listOf("phone", "virtual"))

/** A cheap fingerprint of what is visible; 0 when nothing can be read. */
private fun signature(s: ScreenService): Int {
    val root = s.root() ?: return 0
    var hash = root.packageName?.hashCode() ?: 0
    var count = 0
    val r = android.graphics.Rect()
    fun walk(n: AccessibilityNodeInfo, depth: Int) {
        if (depth > 40 || count > 400 || !n.isVisibleToUser) return
        count++
        n.getBoundsInScreen(r)
        for (part in listOf(n.text?.toString(), n.contentDescription?.toString(), n.isChecked, n.isSelected, n.isFocused, r.left, r.top, r.right, r.bottom)) {
            hash = 31 * hash + (part?.hashCode() ?: 0)
        }
        for (i in 0 until n.childCount) walk(n.getChild(i) ?: continue, depth + 1)
    }
    walk(root, 0)
    return hash
}

/**
 * The one place that decides how an action is carried out: on the second screen or the phone's own, with a
 * check before acting that the screen is still the expected one, and a check afterwards of what happened.
 */
internal fun DeviceTools.route(tool: Tool): Tool {
    val name = tool.name
    val virtualToo = name in ON_VIRTUAL
    if (!virtualToo && name !in ACTS && name !in PHONE_SCREEN_ONLY) return tool
    return Tool(
        name, tool.description, if (virtualToo) tool.params + display else tool.params,
        // The second screen can need a while to start the first time.
        if (virtualToo) maxOf(tool.timeoutSeconds, 75) else tool.timeoutSeconds,
        tool.available, tool.counts, tool.exclusive
    ) { a ->
        val choice = app.config.screenChoice
        val asked = a.string("display")
        // Volume and media keys do not touch any screen.
        val noScreen = name == "press_key" && a.string("key").let { it.startsWith("volume") || it.startsWith("media") }
        if (choice == "virtual" && name in PHONE_SCREEN_ONLY) throw ToolException("owner_virtual_only",
            "The owner lets you work only on the virtual display, and $name has no version there. " +
                "Use open_app, get_screen, tap, swipe, scroll and type, or ask the owner to change the screen setting.")
        if (choice == "phone" && asked == "virtual") throw ToolException("owner_phone_only",
            "The owner lets you work only on the phone's own screen. Send the action without display, or ask the owner to change the setting.")
        if (virtualToo && !noScreen && (asked == "virtual" || choice == "virtual")) onVirtual(name, a) else onPhone(tool, a)
    }
}

private fun DeviceTools.onPhone(tool: Tool, a: Args): Output {
    val s = ScreenService.running.value
    if (s != null && tool.name in BY_POSITION && a.int("element") == null) {
        val front = front(s)
        val expected = expectedApp
        if (expected != null && front.isNotEmpty() && front != expected) {
            expectedApp = null
            throw ToolException("screen_changed", "${appName(front)} is in front, not ${appName(expected)}. " +
                "The owner may be using the phone. Call get_screen before acting.")
        }
    }
    val key = a.string("key")
    val check = tool.name in ACTS && s != null && !key.startsWith("volume") && !key.startsWith("media")
    val before = if (check) signature(s!!) else 0
    val out = tool.run(a)
    if (!check || out.isError || before == 0) return out
    var after = signature(s!!)
    // Slow screens get one more look before being called unchanged.
    if (after == before) { Thread.sleep(700); after = signature(s) }
    return out.copy(text = out.text + if (after != before) " The screen changed." else
        " No change is visible in the interface; check before repeating (games and videos need a screenshot to check).")
}

private fun DeviceTools.onVirtual(action: String, a: Args): Output {
    paused()
    val screen = app.virtual
    screen.unavailableReason()?.let { throw ToolException("virtual_display_unavailable", it) }

    fun pixels(x: Int, y: Int) = x.coerceIn(0, 1000) / 1000f * (screen.width - 1) to y.coerceIn(0, 1000) / 1000f * (screen.height - 1)
    fun node(id: Int) = virtualNodes.getOrNull(id - 1)
        ?: throw ToolException("stale_element", "Call get_screen with display=virtual again")
    fun at(): Pair<Float, Float> {
        a.int("element")?.let { id -> return node(id).bounds.run { exactCenterX() to exactCenterY() } }
        a.string("label").takeIf { it.isNotBlank() }?.let { wanted ->
            val nodes = screen.read().orEmpty()
            val found = Matching.control(nodes.map { it.label }, nodes.map { "clickable" in it.traits }, wanted)
            if (found is Match.Many) throw ToolException("ambiguous", "Several controls match \"$wanted\". Call get_screen with display=virtual and use element.")
            if (found !is Match.One) throw ToolException("not_found", "Nothing on the virtual display is called \"$wanted\"")
            virtualNodes = nodes
            return nodes[found.index].bounds.run { exactCenterX() to exactCenterY() }
        }
        val x = a.int("x") ?: throw ToolException("bad_arguments", "Give element, or x and y")
        val y = a.int("y") ?: throw ToolException("bad_arguments", "Give element, or x and y")
        return pixels(x, y)
    }
    /** The same approvals as on the phone's own screen. */
    fun guardVirtual(point: Pair<Float, Float>?) {
        val pkg = screen.front()
        if (pkg == context.packageName) throw ToolException("blocked", "Phone Use's own screens cannot be controlled")
        val nodes = screen.read()
        val label = point?.let { (x, y) ->
            ScreenText.pressedName(nodes.orEmpty().filter { it.bounds.contains(x.toInt(), y.toInt()) }
                .sortedBy { it.bounds.width().toLong() * it.bounds.height() }
                .map { it.label to ("clickable" in it.traits) }, Sensitive::needsConfirmation)
        }.orEmpty()
        val system = listOf("com.android.settings", "com.android.vending").any { it in pkg }
        val title = "risky buttons in ${appName(pkg)}"
        if (system || Sensitive.needsConfirmation(label)) {
            ask(ScreenService.running.value, "Press \"${label.ifBlank { "a control" }.take(60)}\" in ${appName(pkg)} (virtual display)", "press:$pkg", title)
        } else if (nodes == null && point != null) {
            ask(ScreenService.running.value, "Touch ${appName(pkg)} on the virtual display, where buttons cannot be read",
                "blind:$pkg", "unread touches in ${appName(pkg)} on the virtual display")
        }
    }
    /** A sideways stroke that starts on a risky control may be a slider, as on the phone. */
    fun slider(from: Pair<Float, Float>, to: Pair<Float, Float>) =
        kotlin.math.abs(to.first - from.first) > kotlin.math.abs(to.second - from.second) && screen.read().orEmpty()
            .any { it.bounds.contains(from.first.toInt(), from.second.toInt()) && Sensitive.needsConfirmation(it.label) }
    fun done(text: String): Output {
        Thread.sleep(600)
        return Output("$text Virtual display, front app: ${appName(screen.front())}.")
    }

    return when (action) {
        "open_app" -> {
            val wanted = a.string("app").trim()
            val apps = launchable()
            val match = pick(apps, wanted)
            screen.launch(match.second)
            val opened = done("Opened ${match.first}. If it was open on the phone, it may have moved.")
            Output(opened.text + openApps())
        }
        "get_screen" -> {
            val pkg = screen.front()
            if (pkg == context.packageName) throw ToolException("blocked", "Phone Use's own screens cannot be read")
            // Some apps take a few seconds to show anything, and some draw everything themselves and offer no controls.
            var nodes = screen.read()
            var tries = 0
            while (nodes != null && nodes.none { "clickable" in it.traits || "editable" in it.traits } && tries++ < 3) {
                Thread.sleep(1200)
                nodes = screen.read()
            }
            virtualNodes = nodes.orEmpty()
            val lines = virtualNodes.mapIndexed { i, n ->
                "[${i + 1}] ${n.kind} \"${n.label}\" at ${n.bounds.centerX() * 1000 / screen.width},${n.bounds.centerY() * 1000 / screen.height} ${n.traits}".trimEnd()
            }
            val blind = virtualNodes.none { "clickable" in it.traits || "editable" in it.traits }
            val picture = if (blind && screenshotsAllowed()) runCatching { screen.screenshot() }.getOrNull() else null
            val advice = when {
                !blind -> ""
                picture != null -> "\nThis app shows no controls to read. Look at the attached picture and use tap or swipe with x and y (0-1000)."
                else -> "\nThis app shows no controls to read. Ask the owner to switch on \"Allow screenshots\", then use screenshot " +
                    "with display=virtual and tap with x and y (0-1000)."
            }
            Output("Virtual display. App: ${appName(pkg)} ($pkg)\nCoordinates are 0-1000.\n" + lines.joinToString("\n") + advice + openApps(), image = picture)
        }
        "screenshot" -> {
            if (!screenshotsAllowed()) throw ToolException("screenshots_not_allowed", "Ask the owner to switch on \"Allow screenshots\" on the Phone Use home screen")
            Output("Screenshot of the virtual display.", image = screen.screenshot())
        }
        "tap" -> {
            val point = at()
            guardVirtual(point)
            screen.touch(point.first, point.second, point.first, point.second, if (a.flag("long")) 800 else 60)
            done("Pressed.")
        }
        "swipe" -> {
            val from = pixels(a.int("x1")!!, a.int("y1")!!)
            val to = pixels(a.int("x2")!!, a.int("y2")!!)
            val dx = to.first - from.first
            val dy = to.second - from.second
            // As on the phone: a swipe that barely moves is a press, and a sideways one may be a slider.
            val press = ScreenText.isPress(dx, dy, 24 * screen.dpi / 160f)
            guardVirtual(if (press || slider(from, to)) from else null)
            screen.touch(from.first, from.second, to.first, to.second)
            done("Swiped.")
        }
        "scroll" -> {
            val (from, to) = when (a.string("direction")) {
                "down" -> pixels(500, 750) to pixels(500, 300)
                "up" -> pixels(500, 300) to pixels(500, 750)
                "right" -> pixels(800, 500) to pixels(200, 500)
                else -> pixels(200, 500) to pixels(800, 500)
            }
            guardVirtual(if (slider(from, to)) from else null)
            screen.touch(from.first, from.second, to.first, to.second)
            done("Scrolled ${a.string("direction")}.")
        }
        "type" -> {
            a.int("element")?.let { id ->
                val n = node(id)
                if ("password" in n.traits) throw ToolException("blocked", "Phone Use does not type into password fields")
                screen.touch(n.bounds.exactCenterX(), n.bounds.exactCenterY(), n.bounds.exactCenterX(), n.bounds.exactCenterY())
                Thread.sleep(300)
            }
            val fields = screen.read()
            // Without an element number the text goes to whatever has the focus, which may be a password field.
            if (fields.orEmpty().any { "password" in it.traits && "focused" in it.traits }) {
                throw ToolException("blocked", "Phone Use does not type into password fields")
            }
            // Without readable controls there is no telling a password field apart, so the owner is asked.
            if (fields == null) guardVirtual(0f to 0f)
            screen.type(a.string("text"))
            if (a.flag("submit")) {
                val pkg = screen.front()
                ask(ScreenService.running.value, "Submit this text in ${appName(pkg)}:\n${ScreenText.preview(a.string("text"), 200)}", "submit:$pkg", "submitting text in ${appName(pkg)}")
                screen.press(KeyEvent.KEYCODE_ENTER)
            }
            done("Typed. The clipboard was used and cleared.")
        }
        else -> {
            // There is no launcher or app switcher on this screen, so these answer with what can be switched to.
            if (a.string("key") == "home" || a.string("key") == "recents") {
                return Output("This screen has no launcher." + openApps().ifEmpty { "\nOpen any app with open_app and display=virtual." })
            }
            when (a.string("key")) {
                "back" -> screen.press(KeyEvent.KEYCODE_BACK)
                "enter" -> {
                    val pkg = screen.front()
                    ask(ScreenService.running.value, "Press enter in ${appName(pkg)} (virtual display)", "submit:$pkg", "submitting text in ${appName(pkg)}")
                    screen.press(KeyEvent.KEYCODE_ENTER)
                }
                else -> throw ToolException("unsupported", "A virtual display has back, enter, home and recents")
            }
            done("Pressed ${a.string("key")}.")
        }
    }
}

/** What can be switched to on the virtual display, for the client; empty when nothing is open. */
private fun DeviceTools.openApps(): String {
    val open = app.virtual.apps().filter { it != context.packageName }
    if (open.isEmpty()) return ""
    return "\nOpen on this screen: " + open.joinToString { "${appName(it)} ($it)" } +
        ". Switch with open_app and display=virtual; it returns where you left it."
}

/** Opening and closing the second screen. */
internal fun DeviceTools.virtualTools(): List<Tool> = listOf(
    Tool("virtual_display", "The second screen: status says whether it can be used, apps lists what is open on it, close removes it. " +
        "Use display=virtual on open_app, get_screen, screenshot, tap, swipe, scroll, type and press_key to work there.",
        listOf(Param("op", Type.STRING, "What to do", required = true, choices = listOf("status", "apps", "close"))), timeoutSeconds = 30) { a ->
        if (a.string("op") == "close") {
            app.virtual.close()
            Output("Closed.")
        } else if (a.string("op") == "apps") {
            Output(if (app.virtual.open) openApps().trim().ifEmpty { "Nothing is open on it." } else "It is not open.")
        } else {
            val why = app.virtual.unavailableReason()
            Output(why ?: "Available; ${if (app.virtual.open) "open now" else "not open"}.")
        }
    }
)
