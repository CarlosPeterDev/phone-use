package dev.carlospeter.phoneuse

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.webkit.MimeTypeMap
import dev.carlospeter.phoneuse.core.Json
import dev.carlospeter.phoneuse.core.Output
import dev.carlospeter.phoneuse.core.Param
import dev.carlospeter.phoneuse.core.ScreenText
import dev.carlospeter.phoneuse.core.Sensitive
import dev.carlospeter.phoneuse.core.Tool
import dev.carlospeter.phoneuse.core.ToolException
import dev.carlospeter.phoneuse.core.Type

private val element = Param("element", Type.INTEGER, "Number from get_screen")
private val duration = Param("duration_ms", Type.INTEGER, "How long, in milliseconds")
private val timeout = Param("timeout", Type.INTEGER, "Seconds to wait, up to 60")
private val appParam = Param("app", Type.STRING, "Name or package", required = true)

/** A node's words as they may be given to the AI: codes in the notification shade stay hidden. */
private fun shown(n: AccessibilityNodeInfo, text: CharSequence?, codeAround: Boolean): String = text?.toString().orEmpty().let {
    if (codeAround || n.packageName?.toString() == "com.android.systemui") ScreenText.hideCodes(it, codeAround) else it
}

/** Where a finger goes to look further in [direction]; it moves the opposite way. */
private fun swipeFor(direction: String, area: Rect): Pair<Pair<Float, Float>, Pair<Float, Float>> {
    fun at(fx: Float, fy: Float) = area.left + area.width() * fx to area.top + area.height() * fy
    return when (direction) {
        "down" -> at(.5f, .75f) to at(.5f, .3f)
        "up" -> at(.5f, .3f) to at(.5f, .75f)
        "right" -> at(.8f, .5f) to at(.2f, .5f)
        else -> at(.2f, .5f) to at(.8f, .5f)
    }
}

/** A screen position in pixels for [a]'s element or x and y. */
private fun DeviceTools.target(a: dev.carlospeter.phoneuse.core.Args): Pair<Float, Float> {
    val id = a.int("element")
    val (w, h) = screenSize()
    if (id != null) element(id).let { return it.bounds.exactCenterX() to it.bounds.exactCenterY() }
    val tx = a.int("x") ?: throw ToolException("bad_arguments", "Give element, or x and y")
    val ty = a.int("y") ?: throw ToolException("bad_arguments", "Give element, or x and y")
    return px(tx, w) to px(ty, h)
}

/** The same approvals as a tap, for every place a gesture touches: system pages ask once, else by label. */
private fun DeviceTools.approve(s: ScreenService, points: List<Pair<Float, Float>>) {
    val labels = points.map { (px, py) ->
        if (s.onOverlay(px.toInt(), py.toInt())) throw ToolException("blocked", "That is Phone Use's own control")
        pressName(s, px, py)
    }
    guard(s, labels.firstOrNull { Sensitive.needsConfirmation(it) } ?: labels.first())
}

/** "x,y x,y x,y" in 0-1000, as pixels. */
private fun DeviceTools.points(text: String): List<Pair<Float, Float>> {
    val (w, h) = screenSize()
    val found = text.trim().split(Regex("\\s+")).map { pair ->
        val (x, y) = pair.split(',').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }
            ?: throw ToolException("bad_arguments", "Write points as x,y x,y in 0-1000")
        px(x, w) to px(y, h)
    }
    if (found.isEmpty() || found.size > 100) throw ToolException("bad_arguments", "Give 1 to 100 points")
    return found
}

private fun path(points: List<Pair<Float, Float>>) = Path().apply {
    moveTo(points[0].first, points[0].second)
    points.drop(1).forEach { lineTo(it.first, it.second) }
    if (points.size == 1) lineTo(points[0].first + 1, points[0].second)
}

private fun DeviceTools.field(id: Int?): AccessibilityNodeInfo {
    val node = id?.let { element(it).node }
        ?: service().root()?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        ?: throw ToolException("no_field", "No text field is focused. Tap one first.")
    if (node.isPassword) throw ToolException("blocked", "Phone Use does not touch password fields")
    return node
}

private fun setText(node: AccessibilityNodeInfo, text: String) {
    val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
    if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) throw ToolException("failed", "The field did not accept text")
}

private fun current(node: AccessibilityNodeInfo) = if (node.isShowingHintText) "" else node.text?.toString() ?: ""

/** Polls until [probe] answers, or says it timed out. */
private fun waitFor(seconds: Int?, what: String, probe: () -> String?): Output {
    val end = System.currentTimeMillis() + (seconds ?: 20).coerceIn(1, 60) * 1000L
    while (true) {
        try {
            probe()?.let { return Output(it) }
        } catch (e: ToolException) {
            // Android has no readable window for a moment while apps change.
            if (e.code != "no_window") throw e
        }
        if (System.currentTimeMillis() >= end) throw ToolException("timeout", "Timed out waiting for $what")
        Thread.sleep(500)
    }
}

/** What is visible, for noticing change. It leaves the client's element numbers as they are. */
private fun DeviceTools.snapshot(): String = describeScreen(service())

private fun DeviceTools.match(query: String): String? {
    readScreen(service())
    val i = elements.indexOfFirst { it.label.contains(query, true) || it.node.viewIdResourceName?.contains(query, true) == true }
    if (i < 0) return null
    val (w, h) = screenSize()
    val e = elements[i]
    return "Found element [${i + 1}] \"${e.label}\" at ${e.bounds.centerX() * 1000 / w},${e.bounds.centerY() * 1000 / h}."
}

private fun DeviceTools.foreground(): String {
    repeat(8) {
        service().root()?.packageName?.toString()?.let { return it }
        Thread.sleep(250)
    }
    throw ToolException("no_window", "Android reports no readable window right now")
}

/** Any installed app Android lets Phone Use see, by name or package. */
private fun DeviceTools.find(wanted: String): Pair<String, String> {
    if (runCatching { context.packageManager.getPackageInfo(wanted, 0) }.isSuccess) return appName(wanted) to wanted
    return pick(launchable(), wanted)
}

private val streams = mapOf(
    "media" to AudioManager.STREAM_MUSIC, "ring" to AudioManager.STREAM_RING,
    "alarm" to AudioManager.STREAM_ALARM, "notification" to AudioManager.STREAM_NOTIFICATION
)

private fun DeviceTools.volume(stream: String): Int {
    val audio = context.getSystemService(AudioManager::class.java)
    val s = streams.getValue(stream)
    return audio.getStreamVolume(s) * 100 / audio.getStreamMaxVolume(s).coerceAtLeast(1)
}

private fun DeviceTools.brightness() = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0) * 100 / 255

private fun DeviceTools.global(action: Int, text: String): Output {
    val s = screen()
    if (!s.performGlobalAction(action)) throw ToolException("failed", "Android did not accept that")
    return done(s, text)
}

/** Actions added after the first version of the single tool. */
internal fun DeviceTools.more(): List<Tool> = listOf(
    Tool("double_tap", "Tap twice on an element or position.", listOf(element, x, y), timeoutSeconds = 30) { a ->
        val s = service()
        val at = target(a)
        approve(s, listOf(at))
        s.dispatch(listOf(StrokeDescription(path(listOf(at)), 0, 50), StrokeDescription(path(listOf(at)), 150, 50)))
        done(s, "Double tapped.")
    },
    Tool("long_press", "Press and hold an element or position.", listOf(element, x, y, duration), timeoutSeconds = 30) { a ->
        val s = service()
        val at = target(a)
        approve(s, listOf(at))
        s.gesture(path(listOf(at)), (a.int("duration_ms") ?: 800).coerceIn(500, 5000).toLong())
        done(s, "Held.")
    },
    Tool("drag_drop", "Pick something up at x1,y1 and drop it at x2,y2.",
        listOf("x1", "y1", "x2", "y2").map { Param(it, Type.INTEGER, "0-1000", required = true) }, timeoutSeconds = 30) { a ->
        val s = service()
        val (w, h) = screenSize()
        val from = px(a.int("x1")!!, w) to px(a.int("y1")!!, h)
        val to = px(a.int("x2")!!, w) to px(a.int("y2")!!, h)
        approve(s, listOf(from, to))
        s.drag(from.first, from.second, to.first, to.second, 700, 600)
        done(s, "Dragged.")
    },
    Tool("draw_path", "Draw one continuous line through points.",
        listOf(Param("points", Type.STRING, "x,y x,y ... in 0-1000; separate strokes of multi_touch with ;", required = true), duration),
        timeoutSeconds = 30) { a ->
        val s = service()
        val line = points(a.string("points"))
        approve(s, listOf(line.first(), line.last()))
        s.gesture(path(line), (a.int("duration_ms") ?: 800).coerceIn(50, 10_000).toLong())
        done(s, "Drawn.")
    },
    Tool("multi_touch", "Move several fingers at once, for pinch and zoom.",
        listOf(Param("points", Type.STRING, "x,y x,y ... in 0-1000; separate strokes of multi_touch with ;", required = true), duration),
        timeoutSeconds = 30) { a ->
        val s = service()
        val fingers = a.string("points").split(';').filter { it.isNotBlank() }.map { points(it) }
        if (fingers.size !in 2..5) throw ToolException("bad_arguments", "Give 2 to 5 strokes separated by ;")
        approve(s, fingers.flatMap { listOf(it.first(), it.last()) })
        val ms = (a.int("duration_ms") ?: 500).coerceIn(50, 5000).toLong()
        s.dispatch(fingers.map { StrokeDescription(path(it), 0, ms) })
        done(s, "Moved ${fingers.size} fingers.")
    },
    Tool("scroll", "Scroll the screen, or one element, to see more in a direction.",
        listOf(Param("direction", Type.STRING, "Where to look", required = true, choices = listOf("up", "down", "left", "right")), element),
        timeoutSeconds = 30) { a ->
        val s = service()
        val (w, h) = screenSize()
        val area = a.int("element")?.let { element(it).bounds } ?: Rect(0, 0, w, h)
        val (from, to) = swipeFor(a.string("direction"), area)
        guardSideways(s, from, to)
        s.gesture(path(listOf(from, to)), 350)
        done(s, "Scrolled ${a.string("direction")}.")
    },
    Tool("scroll_to", "Scroll until the control or text in label is on screen, and give its number. Saves reading the screen after every scroll.",
        listOf(Param("label", Type.STRING, "The words to find", required = true),
            Param("direction", Type.STRING, "Where to look", choices = listOf("up", "down", "left", "right")), element),
        timeoutSeconds = 70) { a ->
        val s = service()
        val wanted = a.string("label").trim()
        if (wanted.isEmpty()) throw ToolException("bad_arguments", "Give label")
        val direction = a.string("direction").ifEmpty { "down" }
        val (w, h) = screenSize()
        val area = a.int("element")?.let { element(it).bounds } ?: Rect(0, 0, w, h)
        val app = front(s)
        var last = ""
        var still = 0
        var turns = 0
        val end = System.currentTimeMillis() + 55_000
        while (true) {
            // Checked each time round: the owner may pause, lock the phone or switch apps while this scrolls.
            service()
            if (front(s) != app) throw ToolException("screen_changed", "Another app came to the front while scrolling. Call get_screen.")
            // Reading renumbers the elements, so the numbers always belong to what is on screen now.
            val seen = readScreen(s)
            val i = elements.indexOfFirst { it.name.contains(wanted, true) }
            if (i >= 0) {
                val e = elements[i]
                return@Tool Output("Found [${i + 1}] \"${e.name}\" at ${e.bounds.centerX() * 1000 / w},${e.bounds.centerY() * 1000 / h} " +
                    "after $turns scroll(s).")
            }
            if (seen == last) still++ else still = 0
            last = seen
            if (still >= 2 || turns >= 20 || System.currentTimeMillis() > end) throw ToolException("not_found",
                "\"$wanted\" was not found after $turns scroll(s)" + (if (still >= 2) "; the screen stopped moving." else ".") +
                    " Try the other direction or call get_screen.")
            val (from, to) = swipeFor(direction, area)
            guardSideways(s, from, to)
            s.gesture(path(listOf(from, to)), 350)
            turns++
            settle()
        }
        // The loop only leaves by returning or throwing; this gives the block its type.
        error("unreachable")
    },
    Tool("press_key", "Press a key or system button.",
        listOf(Param("key", Type.STRING, "Which key", required = true, choices = listOf(
            "back", "home", "recents", "notifications", "quick_settings", "power_menu", "enter",
            "volume_up", "volume_down", "media_play_pause", "media_next", "media_previous"))),
        timeoutSeconds = 30) { a ->
        paused()
        val key = a.string("key")
        val audio = context.getSystemService(AudioManager::class.java)
        fun media(code: Int): Output {
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            return Output("Pressed $key.")
        }
        when (key) {
            "back" -> global(AccessibilityService.GLOBAL_ACTION_BACK, "Pressed back.")
            "home" -> global(AccessibilityService.GLOBAL_ACTION_HOME, "Pressed home.")
            "recents" -> global(AccessibilityService.GLOBAL_ACTION_RECENTS, "Opened recents.")
            "notifications" -> global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Opened notifications.")
            "quick_settings" -> global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, "Opened quick settings.")
            "power_menu" -> global(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG, "Opened the power menu.")
            "volume_up" -> { audio.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); Output("Volume up.") }
            "volume_down" -> { audio.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); Output("Volume down.") }
            "media_play_pause" -> media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "media_next" -> media(KeyEvent.KEYCODE_MEDIA_NEXT)
            "media_previous" -> media(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            else -> {
                val s = service()
                val node = field(null)
                submit(s, node, current(node))
                done(s, "Pressed enter.")
            }
        }
    },
    Tool("clear_text", "Empty a text field.", listOf(element)) { a ->
        val s = service()
        setText(field(a.int("element")), "")
        done(s, "Cleared.")
    },
    Tool("append_text", "Add text to the end of a field.", listOf(Param("text", Type.STRING, "Text", required = true), element)) { a ->
        val s = service()
        val node = field(a.int("element"))
        setText(node, current(node) + a.string("text"))
        done(s, "Added.")
    },
    Tool("select_text", "Select part of a field's text, or all of it.",
        listOf(Param("start", Type.INTEGER, "First character, from 0"), Param("end", Type.INTEGER, "Character after the last"), element)) { a ->
        val s = service()
        val node = field(a.int("element"))
        val length = current(node).length
        val from = (a.int("start") ?: 0).coerceIn(0, length)
        val to = (a.int("end") ?: length).coerceIn(from, length)
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, from)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, to)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)) throw ToolException("failed", "The field did not accept a selection")
        done(s, "Selected characters $from to $to.")
    },
    Tool("get_element_details", "Everything Android says about one element.", listOf(element.copy(required = true))) { a ->
        service()
        val e = element(a.int("element")!!)
        val n = e.node
        val r = Rect().also(n::getBoundsInScreen)
        Output(listOf(
            "label: ${e.label}", "class: ${n.className}", "id: ${n.viewIdResourceName}", "package: ${n.packageName}",
            "bounds: ${r.left},${r.top} to ${r.right},${r.bottom} pixels",
            "text: ${if (n.isPassword) "(password)" else shown(n, n.text, e.codeAround)}",
            "description: ${shown(n, n.contentDescription, e.codeAround)}", "hint: ${shown(n, n.hintText, e.codeAround)}",
            "clickable: ${n.isClickable}", "long clickable: ${n.isLongClickable}", "editable: ${n.isEditable}", "scrollable: ${n.isScrollable}",
            "checkable: ${n.isCheckable}", "checked: ${n.isChecked}", "enabled: ${n.isEnabled}", "focused: ${n.isFocused}", "selected: ${n.isSelected}"
        ).joinToString("\n"))
    },
    Tool("wait_for_element", "Wait until an element whose label or id contains query is on screen.",
        listOf(Param("query", Type.STRING, "Part of the name", required = true), timeout), timeoutSeconds = 70, exclusive = false) { a ->
        waitFor(a.int("timeout"), "the element") { match(a.string("query")) }
    },
    Tool("wait_for_text", "Wait until text appears on screen, or disappears with gone=true.",
        listOf(Param("text", Type.STRING, "Text", required = true), Param("gone", Type.BOOLEAN, "Wait for it to go"), timeout),
        timeoutSeconds = 70, exclusive = false) { a ->
        val gone = a.flag("gone")
        waitFor(a.int("timeout"), "the text") {
            if (snapshot().contains(a.string("text"), true) != gone) (if (gone) "The text is gone." else "The text is on screen.") else null
        }
    },
    Tool("wait_for_screen_change", "Wait until what is on screen changes.", listOf(timeout), timeoutSeconds = 70, exclusive = false) { a ->
        // The app is part of it: two apps that show nothing readable would otherwise look the same.
        fun now() = service().root()?.packageName?.toString().orEmpty() + "\n" + snapshot()
        val before = now()
        waitFor(a.int("timeout"), "a change") { if (now() != before) "The screen changed." else null }
    },
    Tool("wait_for_app", "Wait until an app is in front.", listOf(appParam, timeout), timeoutSeconds = 70, exclusive = false) { a ->
        val wanted = find(a.string("app"))
        waitFor(a.int("timeout"), wanted.first) { if (foreground() == wanted.second) "${wanted.first} is in front." else null }
    },
    Tool("get_foreground_app", "Which app is in front.") {
        val pkg = foreground()
        Output("${appName(pkg)} ($pkg)")
    },
    Tool("app_info", "Version and permissions of an app.", listOf(appParam)) { a ->
        paused()
        val (name, pkg) = find(a.string("app"))
        val info = context.packageManager.getPackageInfo(pkg, android.content.pm.PackageManager.GET_PERMISSIONS)
        val granted = info.requestedPermissions.orEmpty().filterIndexed { i, _ ->
            (info.requestedPermissionsFlags?.getOrElse(i) { 0 } ?: 0) and android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED != 0
        }
        Output("$name ($pkg), version ${info.versionName}, enabled: ${info.applicationInfo?.enabled}.\n" +
            "Granted: ${granted.joinToString(", ") { it.substringAfterLast('.') }.ifEmpty { "none" }}")
    },
    Tool("open_app_settings", "Open Android's info page for an app.", listOf(appParam)) { a ->
        paused()
        val (name, pkg) = find(a.string("app"))
        launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        Output("Opened the settings of $name.")
    },
    Tool("get_device_state", "Lock, screen, battery, network, volume, brightness and front app right now.") {
        val battery = context.getSystemService(BatteryManager::class.java)
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val network = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        val kind = when {
            network == null -> "none"
            network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            network.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            else -> "other"
        }
        val locked = Lock.locked(context)
        Output(listOf(
            "locked: $locked", "secure lock set: ${Lock.secure(context)}",
            "screen on: ${context.getSystemService(PowerManager::class.java).isInteractive}",
            "battery: ${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%, charging: ${battery.isCharging}",
            "network: $kind", "orientation: ${if (context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"}",
            "media volume: ${volume("media")}%, ring: ${volume("ring")}%", "brightness: ${brightness()}%",
            "front app: ${if (locked || !hasService()) "unknown" else runCatching { appName(foreground()) }.getOrDefault("unknown")}"
        ).joinToString("\n"))
    },
    Tool("open_notification_shade", "Pull down the notifications.") { paused(); global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Opened.") },
    Tool("open_quick_settings", "Pull down quick settings.") { paused(); global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, "Opened.") },
    Tool("get_notifications", "The current notifications, numbered. Needs notification access; one-time codes are hidden.") {
        paused()
        Output(PhoneNotifications.list(context, ::appName))
    },
    Tool("notification_action", "Open, dismiss, press a button of, or reply to a notification.",
        listOf(Param("id", Type.INTEGER, "Number from get_notifications", required = true),
            Param("op", Type.STRING, "What to do", required = true, choices = listOf("open", "dismiss", "button", "reply")),
            Param("button", Type.STRING, "Button name, for button and reply"), Param("text", Type.STRING, "Reply text")),
        timeoutSeconds = 30) { a ->
        paused()
        Output(PhoneNotifications.act(context, a.int("id")!!, a.string("op"), a.string("button"), a.string("text"),
            ask = { what, rule, title -> ask(ScreenService.running.value, what, rule, title) }, sensitive = Sensitive::needsConfirmation))
    },
    Tool("get_clipboard", "Read the clipboard. Android usually allows this only to the app in front.") {
        paused()
        val text = context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
            ?: throw ToolException("unsupported", "Android did not give the clipboard: it is empty, or Phone Use is not the app in front. " +
                "Paste it into a field and read the screen instead.")
        Output(text.take(5000))
    },
    Tool("share_content", "Open Android's share sheet with text or a file, optionally to one app.",
        listOf(Param("text", Type.STRING, "Text"), Param("path", Type.STRING, "File or folder in shared storage, such as Download/a.txt"),
            Param("app", Type.STRING, "Name or package")), timeoutSeconds = 30) { a ->
        paused()
        val send = Intent(Intent.ACTION_SEND)
        if (a.string("path").isNotEmpty()) {
            val f = file(a.string("path"))
            send.type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"
            send.putExtra(Intent.EXTRA_STREAM, shared(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = android.content.ClipData.newRawUri("", shared(f))
        } else {
            if (a.string("text").isEmpty()) throw ToolException("bad_arguments", "Give text or path")
            send.type = "text/plain"
        }
        if (a.string("text").isNotEmpty()) send.putExtra(Intent.EXTRA_TEXT, a.string("text"))
        val target = a.string("app").takeIf { it.isNotEmpty() }?.let { find(it) }
        if (target != null) send.setPackage(target.second)
        ask(ScreenService.running.value, "Share ${a.string("path").ifEmpty { "some text" }} with ${target?.first ?: "an app you pick"}", "share", "sharing text and files")
        launch(if (target != null) send else Intent.createChooser(send, null))
        Output("The share screen is open. Call get_screen to finish.")
    },
    Tool("volume_control", "Set a volume from 0 to 100, or read it without level.",
        listOf(Param("stream", Type.STRING, "Which volume", choices = listOf("media", "ring", "alarm", "notification")),
            Param("level", Type.INTEGER, "0-100"))) { a ->
        paused()
        val stream = a.string("stream").ifEmpty { "media" }
        a.int("level")?.let { level ->
            val audio = context.getSystemService(AudioManager::class.java)
            val s = streams.getValue(stream)
            try {
                audio.setStreamVolume(s, Math.round(level.coerceIn(0, 100) / 100f * audio.getStreamMaxVolume(s)), AudioManager.FLAG_SHOW_UI)
            } catch (e: SecurityException) {
                throw ToolException("not_allowed", "Do Not Disturb blocks changing this volume")
            }
        }
        Output("$stream volume is ${volume(stream)}%.")
    },
    Tool("brightness_control", "Set screen brightness from 0 to 100, or read it without level.",
        listOf(Param("level", Type.INTEGER, "0-100"))) { a ->
        paused()
        a.int("level")?.let { level ->
            if (!Settings.System.canWrite(context)) throw ToolException("not_allowed", "Use action request_access with access=write_settings.")
            val resolver = context.contentResolver
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, (level.coerceIn(0, 100) * 255 / 100).coerceAtLeast(1))
        }
        Output("Brightness is ${brightness()}%.")
    },
    Tool("get_capabilities", "What is switched on, and what each missing permission would unlock. format=json gives a structured report of this phone.",
        listOf(Param("format", Type.STRING, "text or json", choices = listOf("text", "json")))) { a ->
        if (a.string("format") == "json") return@Tool Output(Json.write(capabilities()))
        fun line(ok: Boolean, what: String, how: String) = "${if (ok) "on " else "OFF"} $what${if (ok) "" else " — $how"}"
        Output(listOf(
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            line(hasService(), "screen control, gestures, lock_device", "owner turns on Phone Use in Accessibility settings"),
            line(screenshotsAllowed() && Build.VERSION.SDK_INT >= 30, "screenshot", "needs Android 11 and \"Allow screenshots\""),
            line(Build.VERSION.SDK_INT >= 30, "enter key", "needs Android 11"),
            line(app.config.fullControl, "files, install, Linux", "owner switches on Full control"),
            line(Storage.allowed(context), "all files", "request_access access=all_files"),
            line(context.packageManager.canRequestPackageInstalls(), "install_app", "request_access access=install_apps"),
            line(PhoneNotifications.allowed(context), "get_notifications, notification_action", "request_access access=notification_access"),
            line(Settings.System.canWrite(context), "brightness_control level", "request_access access=write_settings"),
            line(adbReady(), "adb", "Wireless debugging is ${adbStatus()}"),
            line(app.virtual.unavailableReason() == null, "display=virtual", app.virtual.unavailableReason().orEmpty()),
            line(context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
                "unrestricted battery use", "without it Android may stop a long session; request_access access=battery"),
            line(shellStatus() == "paired", "shell (free ADB commands)", shellStatus()),
            "Screen the owner allows: ${screenChoice()}",
            "Never possible: unlocking the phone, reading passwords, other apps' private data without root."
        ).joinToString("\n"))
    },
    Tool("lock_device", "Lock the phone's screen.") {
        paused()
        if (Lock.locked(context)) Output("The phone is already locked.")
        else {
            val s = ScreenService.running.value ?: throw ToolException("accessibility_off",
                "Locking needs Phone Use turned on in Android's Accessibility settings")
            if (!s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) throw ToolException("failed", "Android did not lock the screen")
            val end = System.currentTimeMillis() + 4000
            while (!Lock.locked(context) && System.currentTimeMillis() < end) Thread.sleep(200)
            if (!Lock.locked(context)) throw ToolException("failed", "Asked Android to lock, but the phone still reports unlocked")
            Output("Locked." + if (Lock.secure(context)) " Only the owner can unlock it." else " No PIN, pattern or password is set on this phone.")
        }
    },
    Tool("unlock_device", "Ask the owner to unlock the phone. It cannot unlock by itself.") {
        paused()
        if (!Lock.locked(context)) {
            Output("The phone is already unlocked." + if (app.gate.pending().isEmpty()) "" else " Call wait_for_unlock to run the held work.")
        } else {
            Lock.tellOwner(context, true)
            Output("user_action_required: pending. The owner was asked to unlock with Android's own lock screen. Call wait_for_unlock.")
        }
    }
)

