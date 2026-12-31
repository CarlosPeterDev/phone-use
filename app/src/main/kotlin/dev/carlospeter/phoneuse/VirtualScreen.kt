package dev.carlospeter.phoneuse

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.RemoteException
import android.os.SystemClock
import android.util.Base64
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.carlospeter.phoneuse.adb.AdbLink
import dev.carlospeter.phoneuse.adb.IDisplayService
import dev.carlospeter.phoneuse.core.ToolException
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A second, private screen that Phone Use draws into its own memory, run by the helper started over Wireless
 * debugging. Work happens there while the phone stays free. All calls block, so none may run on the main thread.
 */
class VirtualScreen(private val context: Context) {
    class Node(val label: String, val bounds: Rect, val traits: String, val kind: String)

    val width = 720
    val height = 1560
    val dpi = 300

    private val thread by lazy { HandlerThread("phoneuse-frames").apply { start() } }
    private var reader: ImageReader? = null
    private var service: IDisplayService? = null
    @Volatile private var displayId = -1

    /** What the display shows now, for the owner to watch. */
    val frames = MutableStateFlow<Bitmap?>(null)
    val open: Boolean get() = displayId >= 0
    /** [open], for whatever has to follow it. */
    val live = MutableStateFlow(false)
    /** The owner closed the floating window; the display itself keeps running. */
    val windowHidden = MutableStateFlow(false)

    /** Why it cannot be used, or null when it can. */
    fun unavailableReason(): String? = when {
        Build.VERSION.SDK_INT < AdbLink.MIN_SDK -> "The virtual display needs Android 12 or later."
        !(context.applicationContext as App).config.adbAccess -> "The owner has not allowed Wireless debugging for the AI (Settings, Wireless debugging)."
        !AdbLink.connected() && !AdbLink.paired(context) -> "Phone Use is not paired with Wireless debugging (Settings, Wireless debugging)."
        else -> null
    }

    private fun helper(): IDisplayService {
        val done = CountDownLatch(1)
        var found: IDisplayService? = null
        Handler(context.mainLooper).post { AdbLink.connect(context) { found = it; done.countDown() } }
        done.await(60, TimeUnit.SECONDS)
        return found ?: throw ToolException("virtual_display_unavailable",
            "Could not start it: ${AdbLink.problem?.message ?: "Wireless debugging did not answer."} ${AdbLink.detail}".trim())
    }

    /** The display, made on first use and again if the helper was restarted. */
    @Synchronized
    private fun display(): Pair<IDisplayService, Int> {
        val current = service
        if (current != null && displayId >= 0 && current.asBinder().pingBinder()) return current to displayId
        val helper = helper()
        reader?.close()
        val images = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        images.setOnImageAvailableListener({ source ->
            val image = runCatching { source.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            image.use {
                val plane = it.planes[0]
                val padded = plane.rowStride / plane.pixelStride
                val full = Bitmap.createBitmap(padded, height, Bitmap.Config.ARGB_8888)
                full.copyPixelsFromBuffer(plane.buffer)
                frames.value = if (padded == width) full else Bitmap.createBitmap(full, 0, 0, width, height)
            }
        }, Handler(thread.looper))
        reader = images
        displayId = call { helper.create(images.surface, width, height, dpi) }
        call { helper.hideKeyboard(displayId) }
        service = helper
        // A helper that dies takes its display with it, so the window must not stay.
        runCatching { helper.asBinder().linkToDeath({ if (service === helper) close() }, 0) }
        windowHidden.value = false
        live.value = true
        return helper to displayId
    }

    private fun <T> call(work: () -> T): T = try {
        work()
    } catch (e: RemoteException) {
        throw ToolException("virtual_display_lost", "The connection to the virtual display was lost. Try again.")
    } catch (e: RuntimeException) {
        throw ToolException("virtual_display_failed", e.message ?: "Android refused")
    }

    private fun <T> with(work: (IDisplayService, Int) -> T): T {
        val (helper, id) = display()
        return call { work(helper, id) }
    }

    private fun sent(ok: Boolean) {
        if (!ok) throw ToolException("blocked", "Android or Phone Use blocked input on this screen")
    }

    /** The package in front, or an empty string. */
    fun front(): String = with { s, id -> s.front(id) }

    /** The apps open on the display, front first. */
    fun apps(): List<String> = runCatching { with { s, id -> s.apps(id) } }.getOrDefault("").lines().filter { it.isNotBlank() }

    /** Brings the app left longest to the front, so pressing again goes round all of them. */
    fun next() {
        val open = apps()
        if (open.size > 1) launch(open.last())
    }

    fun launch(pkg: String) {
        val problem = with { s, id -> s.launch(id, pkg) }
        if (problem.isNotEmpty()) throw ToolException("failed", "Could not open it on the virtual display: $problem")
    }

    /** The controls, or null when Android gives none, for example with screen control off or in a game. */
    fun read(): List<Node>? {
        val id = display().second
        if (Build.VERSION.SDK_INT < 30) return null
        val root = ScreenService.running.value?.windowsOnAllDisplays?.get(id)
            ?.sortedByDescending { it.layer }?.firstNotNullOfOrNull { it.root } ?: return null
        val found = mutableListOf<Node>()
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (depth > 40 || found.size >= 150 || !n.isVisibleToUser) return
            val label = if (n.isPassword) "" else
                (n.text?.takeIf { it.isNotBlank() } ?: n.contentDescription ?: n.hintText ?: "").toString().replace('\n', ' ').take(120)
            if (label.isNotBlank() || n.isClickable || n.isEditable || n.isScrollable) {
                val r = Rect().also(n::getBoundsInScreen)
                if (r.width() > 0 && r.height() > 0) found += Node(label, r, listOfNotNull(
                    "clickable".takeIf { n.isClickable }, "editable".takeIf { n.isEditable },
                    "scrollable".takeIf { n.isScrollable }, "password".takeIf { n.isPassword },
                    "focused".takeIf { n.isFocused }
                ).joinToString(" "), n.className?.toString()?.substringAfterLast('.') ?: "View")
            }
            for (i in 0 until n.childCount) walk(n.getChild(i) ?: continue, depth + 1)
        }
        walk(root, 0)
        return found
    }

    /** A JPEG, base64 encoded. */
    fun screenshot(): String {
        display()
        repeat(20) {
            frames.value?.let { bitmap ->
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
                return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }
            Thread.sleep(150)
        }
        throw ToolException("screenshot_failed", "The virtual display has drawn nothing yet. Open an app on it first.")
    }

    /** A touch from one point to another, in pixels of the display. */
    fun touch(x1: Float, y1: Float, x2: Float, y2: Float, holdMs: Long = 60) {
        val down = SystemClock.uptimeMillis()
        with { s, id -> sent(s.touch(id, MotionEvent.ACTION_DOWN, x1, y1, down)) }
        try {
            if (x1 == x2 && y1 == y2) Thread.sleep(holdMs)
            else for (n in 1..12) {
                Thread.sleep(20)
                with { s, id -> s.touch(id, MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * n / 12, y1 + (y2 - y1) * n / 12, down) }
            }
        } finally {
            with { s, id -> s.touch(id, MotionEvent.ACTION_UP, x2, y2, down) }
        }
    }

    fun press(code: Int, meta: Int = 0) = with { s, id ->
        sent(s.key(id, KeyEvent.ACTION_DOWN, code, meta) && s.key(id, KeyEvent.ACTION_UP, code, meta))
    }

    /** Replaces the focused field's text. The helper pastes it, which overwrites the clipboard. */
    fun type(text: String) {
        press(KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        with { s, id -> sent(s.typeText(id, text)) }
    }

    /** Removes the display. Apps keep their data. */
    @Synchronized
    fun close() {
        val current = service
        val id = displayId
        service = null
        displayId = -1
        live.value = false
        if (current != null && id >= 0) runCatching { current.release(id) }
        reader?.close()
        reader = null
        frames.value = null
    }
}
