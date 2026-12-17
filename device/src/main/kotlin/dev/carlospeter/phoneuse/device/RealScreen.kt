package dev.carlospeter.phoneuse.device

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import dev.carlospeter.phoneuse.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The phone's own screen, through the accessibility service. */
class RealScreen(private val context: Context) : DeviceBackend {
    override val mode = Mode.REAL

    override fun unavailableReason(): String? =
        if (ScreenService.current == null) "Screen control is off. Turn it on under Device control." else null

    private fun service() = ScreenService.current ?: throw DeviceException(unavailableReason() ?: "Screen control is off.")

    private fun size() = service().getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds

    override suspend fun currentApp(): String? = withContext(Dispatchers.Main) { ScreenService.current?.rootInActiveWindow?.packageName?.toString() }

    override suspend fun listApps() = withContext(Dispatchers.IO) { installedApps(context) }

    private fun start(intent: Intent) {
        // Started from the accessibility service, which Android lets open screens from the background.
        try {
            service().startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: android.content.ActivityNotFoundException) {
            throw DeviceException("No app can open that.")
        }
    }

    override suspend fun openApp(packageName: String) = withContext(Dispatchers.Main) {
        start(context.packageManager.getLaunchIntentForPackage(packageName) ?: throw DeviceException("That app has no screen to open."))
    }

    override suspend fun openLink(url: String) = withContext(Dispatchers.Main) { start(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    override suspend fun screen(): Screen = withContext(Dispatchers.Main) {
        val service = service()
        service.controlsVisible(false)
        try {
            var seen = read(service)
            // An app that is still opening shows a splash screen with nothing on it, so wait a little.
            var tries = 0
            while (seen.elements.isEmpty() && tries++ < 8) {
                delay(500)
                seen = read(service)
            }
            seen
        } finally {
            service.controlsVisible(true)
        }
    }

    private fun read(service: ScreenService): Screen {
        val root = service.rootInActiveWindow ?: return Screen(null, emptyList(), "The screen could not be read.")
        val b = size()
        return Screen(root.packageName?.toString(), ScreenReader.read(root, b.width(), b.height()))
    }

    override suspend fun screenshot(): Image = withContext(Dispatchers.Main) {
        val service = service()
        service.controlsVisible(false)
        try {
            delay(150)
            service.capture()
        } finally {
            service.controlsVisible(true)
        }
    }

    private fun point(x: Int, y: Int): Pair<Float, Float> {
        val b = size()
        return (x * (b.width() - 1) / 1000f) to (y * (b.height() - 1) / 1000f)
    }

    override suspend fun tap(x: Int, y: Int, long: Boolean) = withContext(Dispatchers.Main) {
        val (px, py) = point(x, y)
        service().gesture(Path().apply { moveTo(px, py) }, if (long) 800 else 60)
    }

    override suspend fun scroll(direction: Direction, area: Element?) = withContext(Dispatchers.Main) {
        val cx = area?.x ?: 500
        val cy = area?.y ?: 500
        val dx = (area?.let { it.right - it.left } ?: 1000) * 3 / 10
        val dy = (area?.let { it.bottom - it.top } ?: 1000) * 3 / 10
        // The finger moves opposite to the direction being looked at.
        val (from, to) = when (direction) {
            Direction.DOWN -> point(cx, cy + dy) to point(cx, cy - dy)
            Direction.UP -> point(cx, cy - dy) to point(cx, cy + dy)
            Direction.RIGHT -> point(cx + dx, cy) to point(cx - dx, cy)
            Direction.LEFT -> point(cx - dx, cy) to point(cx + dx, cy)
        }
        service().gesture(Path().apply { moveTo(from.first, from.second); lineTo(to.first, to.second) }, 300)
    }

    override suspend fun typeText(element: Element?, text: String) = withContext(Dispatchers.Main) {
        val at = element?.let { point(it.x, it.y) }
        val field = service().field(at?.first?.toInt(), at?.second?.toInt()) ?: throw DeviceException("No text field is focused. Tap one first.")
        if (field.isPassword) throw DeviceException("PhoneUse never types into password fields.")
        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) throw DeviceException("The field did not accept the text.")
    }

    override suspend fun key(key: Key) = withContext(Dispatchers.Main) {
        val service = service()
        val done = when (key) {
            Key.BACK -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            Key.HOME -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            Key.RECENTS -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            Key.NOTIFICATIONS -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            Key.ENTER -> service.field(null, null)?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) == true
        }
        if (!done) throw DeviceException("Android did not perform ${key.name.lowercase()}.")
    }
}
