package dev.carlospeter.phoneuse

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import dev.carlospeter.phoneuse.core.AdbCommands
import dev.carlospeter.phoneuse.core.Decision
import dev.carlospeter.phoneuse.core.Match
import dev.carlospeter.phoneuse.core.Matching
import dev.carlospeter.phoneuse.core.ScreenText
import dev.carlospeter.phoneuse.core.ShellPolicy
import dev.carlospeter.phoneuse.core.Output
import dev.carlospeter.phoneuse.core.Param
import dev.carlospeter.phoneuse.core.Rules
import dev.carlospeter.phoneuse.core.SafeFiles
import dev.carlospeter.phoneuse.core.Sensitive
import dev.carlospeter.phoneuse.core.Tool
import dev.carlospeter.phoneuse.core.ToolException
import dev.carlospeter.phoneuse.core.Type

/** Actions that read or touch the screen, or open something on it. They wait while the phone is locked. */
private val NEEDS_UNLOCK = setOf(
    "open_app", "get_screen", "screenshot", "tap", "swipe", "type", "key", "settings", "open_url", "open_file", "install_app",
    "uninstall_app", "request_access", "double_tap", "long_press", "drag_drop", "draw_path", "multi_touch", "scroll", "press_key",
    "clear_text", "append_text", "select_text", "get_element_details", "wait_for_element", "wait_for_text", "wait_for_screen_change",
    "wait_for_app", "open_app_settings", "open_notification_shade", "open_quick_settings", "get_notifications",
    "notification_action", "get_clipboard", "share_content", "scroll_to"
)

private val ASSISTANTS = setOf("com.google.android.googlequicksearchbox", "com.google.android.apps.bard",
    "com.openai.chatgpt", "com.anthropic.claude")

private const val MAX_ELEMENTS = 150

/** The actions of the `phone` tool. Screen coordinates are always 0 to 1000 in each direction. */
class DeviceTools(internal val context: Context, private val linux: Linux) {
    internal class Element(val node: AccessibilityNodeInfo, val label: String, val bounds: Rect, val id: String,
        val codeAround: Boolean = false) {
        /** What the control is called, for the owner and for deciding whether to ask; an icon may only have an id. */
        val name get() = label.ifBlank { id }
    }

    @Volatile internal var elements = emptyList<Element>()
    @Volatile internal var virtualNodes = emptyList<VirtualScreen.Node>()
    /** The app the client last saw or left in front; null when anything may be there. */
    @Volatile internal var expectedApp: String? = null
    internal val app get() = context.applicationContext as App

    /** Screenshots are off until the owner allows them for the running session. */
    internal fun screenshotsAllowed() = app.config.screenshots || app.config.fullControl

    internal fun screenChoice() = when (app.config.screenChoice) {
        "virtual" -> "virtual display only"
        "phone" -> "phone screen only"
        else -> "you choose"
    }

    internal fun hasService() = ScreenService.running.value != null
    internal fun paused() {
        if (BridgeService.state.value.paused) throw ToolException("paused", "The owner paused the session. Wait and try again later.")
    }

    /** The service, after checking that the phone can be acted on and the front app is not Phone Use itself. */
    internal fun service(): ScreenService {
        paused()
        val s = ScreenService.running.value
            ?: throw ToolException("accessibility_off", "Ask the owner to turn on Phone Use in Android's Accessibility settings")
        if (!context.getSystemService(PowerManager::class.java).isInteractive) throw ToolException("screen_off", "The screen is off")
        if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) throw ToolException("device_locked", "The phone is locked")
        if (front(s) == context.packageName) {
            throw ToolException("blocked", "Phone Use's own screens cannot be read or controlled. Use open_app or press_key home to leave.")
        }
        return s
    }

    internal fun front(s: ScreenService) = s.root()?.packageName?.toString() ?: ""

    /** [rule] and [title] name the kind of action, for the owner's Allow, Ask and Never rules. */
    internal fun ask(s: ScreenService?, what: String, rule: String, title: String, fallback: Decision = Decision.ASK, always: Boolean = false) {
        when (Rules.decide(app.config.rule(rule), always || app.config.askFirst, fallback)) {
            Decision.ALLOW -> return
            Decision.NEVER -> throw ToolException("never_allowed", "The owner never allows $title. Do not try another way; tell the user.")
            Decision.ASK -> {}
        }
        if (s == null) throw ToolException("accessibility_off", "This needs the owner's approval, which needs screen control")
        // Nothing that is still running may be able to answer the question for the owner.
        app.jobs.cancelAll()
        when (s.confirm(what, title)) {
            ScreenService.Answer.DENY -> throw ToolException("denied", "The owner did not allow this. Do not retry it; ask the user.")
            ScreenService.Answer.ALWAYS -> {
                app.config.setRule(rule, title, Decision.ALLOW)
                app.config.log("Always allowed: $title")
            }
            ScreenService.Answer.NEVER -> {
                app.config.setRule(rule, title, Decision.NEVER)
                app.config.log("Never allowed: $title")
                throw ToolException("never_allowed", "The owner never allows $title. Do not try another way; tell the user.")
            }
            ScreenService.Answer.ONCE -> {}
        }
    }

    /** Asks first when the control looks consequential or belongs to system settings or the installer. */
    internal fun guard(s: ScreenService, label: String) {
        val owner = front(s)
        val system = listOf("com.android.settings", "packageinstaller", "permissioncontroller", "com.android.vending").any { it in owner }
        if (system || Sensitive.needsConfirmation(label)) ask(
            s, "Press \"${label.ifBlank { "a control" }.take(60)}\" in ${appName(owner)}",
            "press:$owner", "risky buttons in ${appName(owner)}"
        )
    }

    internal fun appName(pkg: String): String = runCatching {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg.ifEmpty { "the current app" })

    internal fun screenSize(): Pair<Int, Int> {
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        context.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(0).getRealMetrics(m)
        return m.widthPixels to m.heightPixels
    }

    internal fun px(x: Int, size: Int) = (x.coerceIn(0, 1000) / 1000f * (size - 1))

    internal fun own(n: AccessibilityNodeInfo): String = if (n.isPassword) "" else
        (n.text?.takeIf { it.isNotBlank() } ?: n.contentDescription?.takeIf { it.isNotBlank() } ?: n.hintText ?: "").toString()

    private fun inner(n: AccessibilityNodeInfo, depth: Int): String = if (depth > 4) "" else buildString {
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            if (c.isClickable) continue
            append(own(c).ifBlank { inner(c, depth + 1) }).append(' ')
            if (length > 100) break
        }
    }.trim()

    /**
     * Whether the notification shade speaks of a code anywhere. The words and the digits are usually separate
     * lines, and an app's own notification layout may report its own package, so the whole window is looked at.
     */
    private fun speaksOfCode(n: AccessibilityNodeInfo, depth: Int = 0): Boolean = depth <= 40 && (
        ScreenText.mentionsCode("${n.text ?: ""} ${n.contentDescription ?: ""}") ||
            (0 until n.childCount).any { i -> n.getChild(i)?.let { speaksOfCode(it, depth + 1) } == true })

    private fun labelOf(n: AccessibilityNodeInfo, codeAround: Boolean = false): String {
        var label = own(n)
        if (label.isBlank() && (n.isClickable || n.isCheckable)) label = inner(n, 0)
        label = label.replace('\n', ' ').take(120)
        // Hidden where it is read, so no action can hand a code from the notification shade to the AI.
        return if (codeAround || n.packageName?.toString() == "com.android.systemui") ScreenText.hideCodes(label, codeAround) else label
    }

    /** The visible controls and texts, and whether there were more than fit. It changes nothing the client relies on. */
    internal fun collect(root: AccessibilityNodeInfo): Pair<List<Element>, Boolean> {
        val found = mutableListOf<Element>()
        var more = false
        val codeAround = root.packageName?.toString() == "com.android.systemui" && speaksOfCode(root)
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (depth > 40 || more || !n.isVisibleToUser) return
            val actionable = n.isClickable || n.isEditable || n.isScrollable || n.isCheckable
            val label = labelOf(n, codeAround)
            if (actionable || label.isNotBlank()) {
                val r = Rect().also(n::getBoundsInScreen)
                if (r.width() > 0 && r.height() > 0) {
                    if (found.size >= MAX_ELEMENTS) { more = true; return }
                    val id = if (label.isBlank() && actionable) ScreenText.idWords(n.viewIdResourceName).take(60) else ""
                    found += Element(n, label, r, id, codeAround)
                }
            }
            for (i in 0 until n.childCount) walk(n.getChild(i) ?: continue, depth + 1)
        }
        walk(root, 0)
        return found to more
    }

    private fun window(s: ScreenService) = s.root() ?: throw ToolException("no_window", "Android reports no readable window right now")

    /** One line for each element, as get_screen lists them. */
    private fun lines(found: List<Element>): String {
        val (w, h) = screenSize()
        val text = StringBuilder()
        found.forEachIndexed { i, e ->
            val n = e.node
            val traits = listOfNotNull(
                if (n.isClickable) "clickable" else null, if (n.isEditable) "editable" else null,
                if (n.isScrollable) "scrollable" else null, if (n.isPassword) "password" else null,
                if (n.isCheckable) (if (n.isChecked) "on" else "off") else null,
                if (n.isSelected) "selected" else null, if (n.isFocused) "focused" else null,
                if (!n.isEnabled) "disabled" else null
            )
            text.append('[').append(i + 1).append("] ").append(n.className?.toString()?.substringAfterLast('.') ?: "View")
                .append(" \"").append(e.label).append('"')
            if (e.id.isNotEmpty()) text.append(" id=\"").append(e.id).append('"')
            text.append(" at ").append(e.bounds.centerX() * 1000 / w).append(',').append(e.bounds.centerY() * 1000 / h)
            if (traits.isNotEmpty()) text.append(' ').append(traits.joinToString(" "))
            text.append('\n')
        }
        return text.toString()
    }

    /** What is on screen as text, without renumbering the elements the client holds. */
    internal fun describeScreen(s: ScreenService): String {
        return lines(collect(window(s)).first)
    }

    /** What a press on this spot is asked about: what is there and the control that would take the press. */
    internal fun pressName(s: ScreenService, x: Float, y: Float): String = ScreenText.pressedName(
        // With no window to read there is no telling what is there, so this fails instead of answering "nothing".
        collect(window(s)).first.filter { it.bounds.contains(x.toInt(), y.toInt()) }
            .sortedBy { it.bounds.width().toLong() * it.bounds.height() }
            .map { it.name to (it.node.isClickable || it.node.isCheckable) },
        Sensitive::needsConfirmation)

    /** A sideways stroke that starts on a risky control may be a slider such as "slide to pay". */
    internal fun guardSideways(s: ScreenService, from: Pair<Float, Float>, to: Pair<Float, Float>) {
        if (kotlin.math.abs(to.first - from.first) <= kotlin.math.abs(to.second - from.second)) return
        val label = pressName(s, from.first, from.second)
        if (Sensitive.needsConfirmation(label)) guard(s, label)
    }

    internal fun readScreen(s: ScreenService): String {
        val root = window(s)
        val (found, more) = collect(root)
        elements = found
        val pkg = root.packageName?.toString() ?: ""
        expectedApp = pkg.ifEmpty { null }
        val little = if (found.count { it.label.isNotBlank() } >= 3) "" else
            "Little can be read here (a game, map, video or custom drawing). Use screenshot if it is allowed.\n"
        val cut = if (more) "More is on screen than the $MAX_ELEMENTS listed. Use scroll_to, or wait_for_element with a name.\n" else ""
        return "App: ${appName(pkg)} ($pkg)\nCoordinates are 0-1000.\n$little$cut${lines(found)}"
    }

    /** The element the client means, only while it still says what it said when the client saw it. */
    internal fun element(id: Int): Element {
        val e = elements.getOrNull(id - 1)?.takeIf { it.node.refresh() }
            ?: throw ToolException("stale_element", "That element is gone. Call get_screen again.")
        // A field's text is what the client changes, so it is not compared.
        if (!e.node.isEditable && !ScreenText.sameControl(e.label, labelOf(e.node, e.codeAround))) throw ToolException("stale_element",
            "That element now reads \"${labelOf(e.node, e.codeAround).take(60)}\", not \"${e.label.take(60)}\". Call get_screen again.")
        return e
    }

    /** The number of the control with these words in a fresh reading of the screen. */
    internal fun byLabel(s: ScreenService, wanted: String): Int {
        readScreen(s)
        val found = Matching.control(elements.map { it.name }, elements.map { it.node.isClickable || it.node.isCheckable }, wanted)
        return when (found) {
            is Match.One -> found.index + 1
            is Match.Many -> throw ToolException("ambiguous", "Several controls match \"$wanted\": " +
                found.indices.take(8).joinToString { "[${it + 1}] \"${elements[it].name.take(40)}\"" } + ". Use element with one of these numbers.")
            Match.None -> throw ToolException("not_found", "Nothing on screen is called \"$wanted\". Use scroll_to, or get_screen to see what there is.")
        }
    }

    /** Presses the keyboard's enter key, asking first unless the field is a search or address box. */
    internal fun submit(s: ScreenService, node: AccessibilityNodeInfo, text: String) {
        if (Build.VERSION.SDK_INT < 30) throw ToolException("unsupported", "Pressing enter needs Android 11; tap the button instead.")
        if (!ScreenText.isSearchBox(node.hintText?.toString(), node.viewIdResourceName, node.contentDescription?.toString())) ask(
            s, "Submit this text in ${appName(front(s))}:\n${ScreenText.preview(text, 200)}", "submit:${front(s)}", "submitting text in ${appName(front(s))}"
        )
        if (!node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
            throw ToolException("failed", "The field did not accept enter")
        }
    }

    internal fun settle() = Thread.sleep(500)

    internal fun done(s: ScreenService, text: String): Output {
        settle()
        val front = front(s)
        expectedApp = front.ifEmpty { null }
        return Output("$text Front app: ${appName(front)}.")
    }

    private fun tap(x: Int, y: Int, long: Boolean) {
        val s = service()
        val (w, h) = screenSize()
        val px = px(x, w)
        val py = px(y, h)
        if (s.onOverlay(px.toInt(), py.toInt())) throw ToolException("blocked", "That is Phone Use's own control")
        s.gesture(Path().apply { moveTo(px, py) }, if (long) 700 else 60)
    }

    internal fun launchable() = context.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.loadLabel(context.packageManager).toString() to it.activityInfo.packageName }
        .filter { it.second != context.packageName }.distinctBy { it.second }.sortedBy { it.first.lowercase() }

    /** The app with that name or package; asks again instead of guessing between equal matches. */
    internal fun pick(apps: List<Pair<String, String>>, wanted: String): Pair<String, String> = when (val found = Matching.app(apps, wanted)) {
        is Match.One -> apps[found.index]
        is Match.Many -> throw ToolException("ambiguous", "Several apps match $wanted: " +
            found.indices.take(8).joinToString { "${apps[it].first} (${apps[it].second})" } + ". Give the full name or the package.")
        Match.None -> throw ToolException("not_found", "No app called $wanted. Use action apps.")
    }

    internal fun full() {
        paused()
        if (!app.config.fullControl) throw ToolException("full_control_off", "The owner has to switch on Full control in Phone Use settings")
    }

    /** A file or folder in shared storage, after checking that the owner allows it. */
    internal fun file(path: String, mustExist: Boolean = true): File {
        full()
        if (!Storage.allowed(context)) throw ToolException("no_storage", "All files access is off. Use action request_access with access=all_files.")
        val f = Storage.resolve(path)
        if (mustExist && !f.exists()) throw ToolException("not_found", "No such file: $path")
        return f
    }

    private fun safely(change: () -> Unit) = try {
        change()
    } catch (e: IOException) {
        throw ToolException("failed", e.message ?: "The file could not be written")
    }

    private fun describe(f: File) = if (f.isDirectory) "${f.name}/" else "${f.name} (${f.length()} bytes)"

    internal fun shared(f: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", f)

    internal fun screen(): ScreenService = ScreenService.running.value
        ?: throw ToolException("accessibility_off", "Screen control is off")

    internal fun launch(intent: Intent) {
        // An enabled accessibility service may start activities from the background.
        expectedApp = null
        screen().startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(1200)
    }

    internal val x = Param("x", Type.INTEGER, "Horizontal position, 0-1000")
    internal val y = Param("y", Type.INTEGER, "Vertical position, 0-1000")
    private val path = Param("path", Type.STRING, "File or folder in shared storage, such as Download/a.txt", required = true)
    private val to = Param("to", Type.STRING, "Destination path", required = true)

    fun all(): List<Tool> = (basic() + more() + adbTools() + shellTools() + placeTools() + virtualTools()).map(::route).onEach { it.needsUnlock = it.name in NEEDS_UNLOCK }

    private fun basic(): List<Tool> = listOf(
        Tool("device_info", "Phone model, Android version, battery, screen size and which capabilities are on.") {
            val battery = context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val (w, h) = screenSize()
            Output(
                "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, battery $battery%, screen ${w}x$h.\n" +
                    "Screen control: ${if (hasService()) "on" else "off"}. Screenshots: ${if (screenshotsAllowed()) "allowed" else "not allowed"}. " +
                    "Full control (files, apps, Linux): ${if (app.config.fullControl) "on" else "off"}. All files access: ${if (Storage.allowed(context)) "on" else "off"}. " +
                    "Installing apps: ${if (context.packageManager.canRequestPackageInstalls()) "allowed" else "not allowed"}. " +
                    "Asks before risky actions: ${if (app.config.askFirst) "yes" else "no"}. " +
                    "Wireless debugging: ${adbStatus()}. Virtual display: ${app.virtual.unavailableReason() ?: "available"}. " +
                    "Screen the owner allows: ${screenChoice()}"
            )
        },
        Tool("apps", "Apps that can be opened, as name and package.") {
            paused()
            Output(launchable().joinToString("\n") { "${it.first} — ${it.second}" })
        },
        Tool("open_app", "Open an app by its name or package.", listOf(Param("app", Type.STRING, "Name or package", required = true))) { a ->
            paused()
            val s = ScreenService.running.value ?: throw ToolException("accessibility_off", "Screen control is off")
            val wanted = a.string("app").trim()
            val apps = launchable()
            val match = pick(apps, wanted)
            val intent = context.packageManager.getLaunchIntentForPackage(match.second)
                ?: throw ToolException("not_found", "${match.first} cannot be opened")
            // An enabled accessibility service may start activities from the background.
            expectedApp = null
            s.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Thread.sleep(1200)
            if (front(s) != match.second) Thread.sleep(1500)
            // An assistant that was answering (Gemini's overlay) can hold the front; leave it and ask once more.
            if (front(s) != match.second) {
                if (front(s) in ASSISTANTS) {
                    s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                    Thread.sleep(800)
                }
                s.startActivity(intent)
                Thread.sleep(1500)
            }
            if (front(s) == match.second) Output("Opened ${match.first}. It is in front. Call get_screen to see it.")
            // Saying it opened when something else is showing would send the next actions to the wrong app.
            else Output("not_in_front: asked Android to open ${match.first}, but ${appName(front(s))} is in front. " +
                "Call get_screen; it may be a permission or sign-in question. If it is your chat app, use display=virtual.", isError = true)
        },
        Tool("get_screen", "Read the visible screen as numbered elements with labels and positions. Use it before and after acting.") {
            Output(readScreen(service()))
        },
        Tool("screenshot", "A picture of the screen. Use only when get_screen is not enough.", timeoutSeconds = 20) {
            val s = service()
            if (!screenshotsAllowed()) throw ToolException("screenshots_not_allowed", "Ask the owner to switch on \"Allow screenshots\" on the Phone Use home screen")
            Output("Screenshot of ${appName(front(s))}.", image = s.capture())
        },
        Tool("tap", "Press an element from get_screen (element), the control with certain words (label), or a position (x, y).",
            listOf(Param("element", Type.INTEGER, "Number from get_screen"), x, y,
                Param("label", Type.STRING, "The words on the control, instead of element or x and y"), Param("long", Type.BOOLEAN, "Press and hold")),
            timeoutSeconds = 30) { a ->
            val s = service()
            val long = a.flag("long")
            val id = a.int("element") ?: a.string("label").takeIf { it.isNotBlank() }?.let { byLabel(s, it) }
            if (id != null) {
                val e = element(id)
                // A plain text cannot be pressed itself, so the press lands on whatever is around it.
                val around = if (e.node.isClickable || e.node.isCheckable) "" else
                    pressName(s, e.bounds.exactCenterX(), e.bounds.exactCenterY())
                guard(s, if (Sensitive.needsConfirmation(around)) around else e.name)
                val action = if (long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
                if (!e.node.performAction(action)) {
                    val (w, h) = screenSize()
                    tap(e.bounds.centerX() * 1000 / w, e.bounds.centerY() * 1000 / h, long)
                }
                done(s, "Pressed \"${e.name}\".")
            } else {
                val tx = a.int("x") ?: throw ToolException("bad_arguments", "Give element, or x and y")
                val ty = a.int("y") ?: throw ToolException("bad_arguments", "Give element, or x and y")
                val (w, h) = screenSize()
                guard(s, pressName(s, px(tx, w), px(ty, h)))
                tap(tx, ty, long)
                done(s, "Pressed $tx,$ty.")
            }
        },
        Tool("swipe", "Swipe from one position to another, for scrolling.",
            listOf("x1", "y1", "x2", "y2").map { Param(it, Type.INTEGER, "0-1000", required = true) }) { a ->
            val s = service()
            val (w, h) = screenSize()
            val from = px(a.int("x1")!!, w) to px(a.int("y1")!!, h)
            val to = px(a.int("x2")!!, w) to px(a.int("y2")!!, h)
            if (s.onOverlay(from.first.toInt(), from.second.toInt())) throw ToolException("blocked", "That is Phone Use's own control")
            val dx = to.first - from.first
            val dy = to.second - from.second
            // A swipe that barely moves is a press, so it is asked about like a tap. A sideways one that starts
            // on a risky control may be a slider such as "slide to pay".
            if (ScreenText.isPress(dx, dy, 24 * context.resources.displayMetrics.density)) {
                guard(s, pressName(s, from.first, from.second))
            } else guardSideways(s, from, to)
            s.gesture(Path().apply { moveTo(from.first, from.second); lineTo(to.first, to.second) }, 300)
            done(s, "Swiped.")
        },
        Tool("type", "Replace the text of a field. Gives the focused field unless element is set.",
            listOf(Param("text", Type.STRING, "Text to put in the field", required = true), Param("element", Type.INTEGER, "Field number from get_screen"),
                Param("submit", Type.BOOLEAN, "Press the keyboard's enter or search key after typing")),
            timeoutSeconds = 30) { a ->
            val s = service()
            val node = a.int("element")?.let { element(it).node }
                ?: s.root()?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?: throw ToolException("no_field", "No text field is focused. Tap one first.")
            if (node.isPassword) throw ToolException("blocked", "Phone Use does not type into password fields")
            val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, a.string("text")) }
            if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) throw ToolException("failed", "The field did not accept text")
            val reads = node.refresh() && !node.isShowingHintText && node.text?.toString() != a.string("text")
            val result = if (reads) "Typed, but the field now reads \"${node.text?.toString().orEmpty().take(100)}\"." else "Typed."
            if (a.flag("submit")) submit(s, node, a.string("text"))
            done(s, result)
        },
        Tool("key", "Press a system key.",
            listOf(Param("key", Type.STRING, "Which key", required = true, choices = listOf("back", "home", "recents", "notifications"))),
            available = ::hasService) { a ->
            paused()
            val s = ScreenService.running.value ?: throw ToolException("accessibility_off", "Screen control is off")
            val action = when (a.string("key")) {
                "back" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
                "home" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
                "recents" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
                else -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            }
            if (!s.performGlobalAction(action)) throw ToolException("failed", "Android did not accept the key")
            done(s, "Done.")
        },
        Tool("settings", "Open a page of Android's settings. It only opens the page.",
            listOf(Param("page", Type.STRING, "Which page", required = true, choices = listOf("main", "wifi", "bluetooth", "display", "sound", "apps", "battery"))),
            available = ::hasService) { a ->
            paused()
            val s = ScreenService.running.value ?: throw ToolException("accessibility_off", "Screen control is off")
            val action = when (a.string("page")) {
                "wifi" -> Settings.ACTION_WIFI_SETTINGS
                "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                "display" -> Settings.ACTION_DISPLAY_SETTINGS
                "sound" -> Settings.ACTION_SOUND_SETTINGS
                "apps" -> Settings.ACTION_APPLICATION_SETTINGS
                "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
                else -> Settings.ACTION_SETTINGS
            }
            expectedApp = null
            s.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            done(s, "Opened.")
        },
        Tool("open_url", "Open a web address or app link.", listOf(Param("url", Type.STRING, "Address with its scheme", required = true))) { a ->
            paused()
            val uri = Uri.parse(a.string("url"))
            if (uri.scheme == null || uri.scheme in listOf("file", "content", "intent", "javascript")) throw ToolException("blocked", "Give a web address or app link")
            launch(Intent(Intent.ACTION_VIEW, uri))
            Output("Opened.")
        },
        Tool("clipboard", "Put text on the clipboard.", listOf(Param("text", Type.STRING, "Text", required = true))) { a ->
            paused()
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Phone Use", a.string("text")))
            Output("Copied.")
        },
        Tool("wait", "Wait for something to load.", listOf(Param("seconds", Type.INTEGER, "1-15", required = true)), exclusive = false) { a ->
            Thread.sleep(a.int("seconds")!!.coerceIn(1, 15) * 1000L)
            Output("Waited.")
        },
        Tool("list_files", "List a folder. Needs full control.", listOf(Param("path", Type.STRING, "Folder, empty for the top")), timeoutSeconds = 60) { a ->
            val folder = file(a.string("path"))
            val items = folder.listFiles()?.sortedBy { it.name.lowercase() }
            // Android hides other apps' folders from ordinary apps; the shell can list them, if the owner allows.
            if (items == null && adbReady() && "/Android" in folder.path) return@Tool Output(adbRead(AdbCommands.Read.LIST, folder.path))
            if (items == null && !folder.exists() && "/Android/" !in folder.path) throw ToolException("not_found", "No such folder")
            if (items == null) throw ToolException("permission_denied", "Android does not let Phone Use list that folder, so its contents are unknown.")
            Output(items.take(500).joinToString("\n", transform = ::describe).ifEmpty { "Empty." })
        },
        Tool("find_files", "Search a folder and its subfolders by name.",
            listOf(Param("query", Type.STRING, "Part of the name", required = true), Param("path", Type.STRING, "Folder, empty for the top"))) { a ->
            val from = file(a.string("path"))
            var unreadable = 0
            val found = from.walkTopDown().maxDepth(8).onEnter { !Thread.currentThread().isInterrupted }
                .onFail { _, _ -> unreadable++ }
                .filter { it.name.contains(a.string("query"), true) }.take(100).toList()
            val skipped = if (unreadable == 0) "" else "\n($unreadable folder(s) could not be read and were not searched.)"
            Output(found.joinToString("\n") { it.path + if (it.isDirectory) "/" else "" }.ifEmpty { "Nothing found." } + skipped)
        },
        Tool("read_file", "Read a text file.", listOf(path)) { a ->
            val f = file(a.string("path"), mustExist = false)
            // Android hides other apps' folders from ordinary apps; the shell can read them, if the owner allows.
            if (!f.canRead() && adbReady() && "/Android/" in f.path) {
                return@Tool Output(adbRead(AdbCommands.Read.CAT, f.path))
            }
            if (!f.canRead() && Regex("/Android/(data|obb)/").containsMatchIn(f.path)) {
                throw ToolException("permission_denied", "Android hides other apps' folders. Wireless debugging can read them when it is on.")
            }
            if (!f.exists()) throw ToolException("not_found", "No such file: ${a.string("path")}")
            if (!f.isFile || f.length() > 200_000) throw ToolException("too_large", "Only text files up to 200 KB. Use action linux for others.")
            Output(f.readText())
        },
        Tool("write_file", "Create, replace or extend a text file; parent folders are made.",
            listOf(path, Param("content", Type.STRING, "Text", required = true), Param("append", Type.BOOLEAN, "Add to the end")), timeoutSeconds = 30) { a ->
            val f = file(a.string("path"), mustExist = false)
            if (f.exists() && !a.flag("append")) ask(ScreenService.running.value, "Replace the file ${f.name}", "replace", "replacing files")
            f.parentFile?.mkdirs()
            if (a.flag("append")) f.appendText(a.string("content")) else safely { SafeFiles.write(f, a.string("content")) }
            Output("Saved ${f.path}.")
        },
        Tool("make_folder", "Create a folder.", listOf(path)) { a ->
            val f = file(a.string("path"), mustExist = false)
            if (!f.isDirectory && !f.mkdirs()) throw ToolException("failed", "Could not create the folder")
            Output("Created ${f.path}.")
        },
        Tool("move", "Move or rename a file or folder.", listOf(path, to), timeoutSeconds = 60) { a ->
            val from = file(a.string("path"))
            val target = file(a.string("to"), mustExist = false)
            if (Storage.isTop(from) || target.path.startsWith(from.path + "/")) throw ToolException("blocked", "That move is not possible")
            if (target.exists()) throw ToolException("exists", "Something is already at the destination")
            target.parentFile?.mkdirs()
            if (!from.renameTo(target)) throw ToolException("failed", "Could not move it. Use copy, then delete.")
            Output("Moved to ${target.path}.")
        },
        Tool("copy", "Copy a file or folder; every file is checked and nothing partial is left.", listOf(path, to), timeoutSeconds = 90) { a ->
            val from = file(a.string("path"))
            val target = file(a.string("to"), mustExist = false)
            if (target.exists() || target.path.startsWith(from.path + "/")) throw ToolException("exists", "The destination must be new and outside the source")
            safely { SafeFiles.copy(from, target) }
            Output("Copied to ${target.path}.")
        },
        Tool("delete", "Delete a file or folder.", listOf(path), timeoutSeconds = 60) { a ->
            val f = file(a.string("path"))
            if (Storage.isTop(f)) throw ToolException("blocked", "The whole storage cannot be deleted")
            ask(ScreenService.running.value, "Delete ${if (f.isDirectory) "the folder and everything in it: " else "the file "}${f.name}", "delete", "deleting files and folders")
            if (!f.deleteRecursively()) throw ToolException("failed", "Could not delete all of it")
            Output("Deleted.")
        },
        Tool("open_file", "Open a file in an app that can show it.", listOf(path), timeoutSeconds = 30) { a ->
            val f = file(a.string("path"))
            val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
            launch(Intent(Intent.ACTION_VIEW).setDataAndType(shared(f), type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            Output("Opened. Call get_screen.")
        },
        Tool("install_app", "Open Android's installer for an APK file, then press Install with get_screen and tap.", listOf(path), timeoutSeconds = 30) { a ->
            val f = file(a.string("path"))
            if (f.extension.lowercase() != "apk") throw ToolException("bad_arguments", "Give an .apk file")
            if (!context.packageManager.canRequestPackageInstalls()) {
                throw ToolException("not_allowed", "Installing is not allowed yet. Use action request_access with access=install_apps.")
            }
            ask(ScreenService.running.value, "Install the app file ${f.name}", "install", "installing app files")
            launch(Intent(Intent.ACTION_VIEW).setDataAndType(shared(f), "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            Output("The installer is open. Call get_screen and press Install.")
        },
        Tool("uninstall_app", "Open Android's uninstall question for an app.", listOf(Param("app", Type.STRING, "Name or package", required = true)), timeoutSeconds = 30) { a ->
            full()
            val wanted = a.string("app")
            val match = launchable().firstOrNull { it.second.equals(wanted, true) || it.first.equals(wanted, true) }
                ?: throw ToolException("not_found", "No app called $wanted")
            ask(ScreenService.running.value, "Uninstall ${match.first}", "uninstall", "uninstalling apps")
            launch(Intent(Intent.ACTION_DELETE, Uri.parse("package:${match.second}")))
            Output("Android is asking. Call get_screen and confirm.")
        },
        Tool("linux", "Run a shell command in the phone's Alpine Linux (as root inside it). Shared storage is /sdcard. " +
            "Add tools with apk add (python3, ffmpeg, git, curl, android-tools). Inside it the command " +
            "phone '{\"action\":\"get_screen\"}' controls the phone, so scripts can automate it. Needs full control.",
            listOf(Param("command", Type.STRING, "Shell command", required = true), Param("seconds", Type.INTEGER, "Time limit, up to 90"),
                Param("background", Type.BOOLEAN, "Start and return a job number")),
            timeoutSeconds = 95, exclusive = false) { a ->
            full()
            val command = a.string("command")
            val asked = "Run in Linux:\n${ScreenText.preview(command)}"
            ask(ScreenService.running.value, asked, "linux", "Linux commands", Decision.ALLOW)
            // Linux may run without asking, but it must not be a way round the rule for deleting.
            if (ShellPolicy.deletesShared(command)) {
                if (app.config.rule("delete") == Decision.NEVER) throw ToolException("never_allowed",
                    "The owner never allows deleting, and this command may delete in phone storage. Tell the user.")
                ask(ScreenService.running.value, asked, "linux-delete", "Linux commands that delete in phone storage")
            }
            if (a.flag("background")) Output("Started job ${linux.start(a.string("command"))}. Check it with action job.")
            else {
                val (code, text) = linux.run(a.string("command"), (a.int("seconds") ?: 60).coerceIn(1, 90))
                Output("exit code $code\n$text", isError = code != 0)
            }
        },
        Tool("job", "Output of a background Linux job; stop=true ends it.",
            listOf(Param("job", Type.INTEGER, "Job number", required = true), Param("stop", Type.BOOLEAN, "End it")), exclusive = false) { a ->
            full()
            Output(linux.job(a.int("job")!!, a.flag("stop")))
        },
        Tool("request_access", "Open the Android page where a missing permission is switched on.",
            listOf(Param("access", Type.STRING, "Which one", required = true,
                choices = listOf("all_files", "install_apps", "notifications", "battery", "developer_options", "notification_access", "write_settings")))) { a ->
            paused()
            val pkg = Uri.parse("package:${context.packageName}")
            launch(when (a.string("access")) {
                "all_files" -> if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg)
                    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
                "install_apps" -> Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg)
                "notifications" -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                "battery" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
                "notification_access" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                "write_settings" -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg)
                else -> Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            })
            Output("The page is open. Use get_screen and tap, or ask the owner to switch it on.")
        }
    )
}
