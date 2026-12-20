package dev.carlospeter.phoneuse.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.carlospeter.phoneuse.core.*
import dev.carlospeter.phoneuse.device.adb.AdbLink
import dev.carlospeter.phoneuse.device.adb.IDisplayService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * A private display that PhoneUse draws into its own memory, run by the helper started over Wireless
 * debugging. The task works there while the phone stays free; the user can watch and touch it.
 */
class VirtualScreen(private val context: Context) : DeviceBackend {
    override val mode = Mode.VIRTUAL

    private val width = 720
    private val height = 1560
    private val dpi = 300

    private val thread by lazy { HandlerThread("phoneuse-frames").apply { start() } }
    private val lock = Mutex()
    private var reader: ImageReader? = null
    @Volatile private var displayId = -1
    private var service: IDisplayService? = null

    private val latest = MutableStateFlow<Bitmap?>(null)

    /** What the display shows now. */
    val frames: StateFlow<Bitmap?> = latest

    override fun unavailableReason(): String? = when {
        Build.VERSION.SDK_INT < AdbLink.MIN_SDK -> "Virtual display needs Android 12 or later."
        !AdbLink.paired(context) -> "Pair with Wireless debugging under Display mode first."
        else -> null
    }

    private suspend fun helper(): IDisplayService = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> AdbLink.connect(context) { c.resume(it) } }
    } ?: throw DeviceException(
        "Could not start the virtual display: ${AdbLink.problem?.message ?: "Wireless debugging did not answer."} " +
            "Open Settings, Display mode, and press Test connection to see which step fails. ${AdbLink.detail}".trim()
    )

    /** The display, created on first use and again if the helper was restarted. */
    private suspend fun display(): Pair<IDisplayService, Int> = lock.withLock {
        val current = service
        if (current != null && displayId >= 0 && current.asBinder().pingBinder()) return current to displayId
        val helper = helper()
        withContext(Dispatchers.IO) {
            reader?.close()
            val images = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
            images.setOnImageAvailableListener({ source ->
                val image = runCatching { source.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                image.use {
                    val plane = it.planes[0]
                    val padded = plane.rowStride / plane.pixelStride
                    val full = Bitmap.createBitmap(padded, height, Bitmap.Config.ARGB_8888)
                    full.copyPixelsFromBuffer(plane.buffer)
                    latest.value = if (padded == width) full else Bitmap.createBitmap(full, 0, 0, width, height)
                }
            }, Handler(thread.looper))
            reader = images
            displayId = helper.create(images.surface, width, height, dpi)
            helper.hideKeyboard(displayId)
        }
        service = helper
        helper to displayId
    }

    private suspend fun <T> with(work: (IDisplayService, Int) -> T): T {
        val (helper, id) = display()
        return withContext(Dispatchers.IO) {
            try {
                work(helper, id)
            } catch (e: android.os.RemoteException) {
                throw DeviceException("The connection to the virtual display was lost.")
            }
        }
    }

    private fun check(sent: Boolean) {
        if (!sent) throw DeviceException("Android or PhoneUse blocked input on this screen.")
    }

    override suspend fun currentApp(): String? = with { s, id -> s.front(id).ifEmpty { "none" } }

    override suspend fun listApps() = withContext(Dispatchers.IO) { installedApps(context) }

    override suspend fun openApp(packageName: String) {
        val problem = with { s, id -> s.launch(id, packageName) }
        if (problem.isNotEmpty()) throw DeviceException("Could not open it on the virtual display: $problem. Try real screen mode.")
    }

    override suspend fun openLink(url: String): Unit = throw DeviceException("Links open in real screen mode only.")

    override suspend fun screen(): Screen {
        val app = currentApp()
        val id = display().second
        return withContext(Dispatchers.Main) {
            // Controls of another display are readable only when screen control is also on.
            val root: AccessibilityNodeInfo? = ScreenService.current?.windowsOnAllDisplays?.get(id)
                ?.sortedByDescending { it.layer }?.firstNotNullOfOrNull { it.root }
            if (root == null) Screen(app, emptyList(), "Controls cannot be read here; use capture_screen. Turning on screen control may help.")
            else Screen(app, ScreenReader.read(root, width, height))
        }
    }

    override suspend fun screenshot(): Image {
        display()
        repeat(20) {
            latest.value?.let { return withContext(Dispatchers.Default) { jpeg(it) } }
            delay(150)
        }
        throw DeviceException("The virtual display has not drawn anything yet. Open an app on it first.")
    }

    private fun px(x: Int) = x * (width - 1) / 1000f
    private fun py(y: Int) = y * (height - 1) / 1000f

    override suspend fun tap(x: Int, y: Int, long: Boolean) {
        val down = SystemClock.uptimeMillis()
        check(with { s, id -> s.touch(id, MotionEvent.ACTION_DOWN, px(x), py(y), down) })
        try {
            delay(if (long) 800 else 60)
        } finally {
            with { s, id -> s.touch(id, MotionEvent.ACTION_UP, px(x), py(y), down) }
        }
    }

    private suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, steps: Int = 12) {
        val down = SystemClock.uptimeMillis()
        check(with { s, id -> s.touch(id, MotionEvent.ACTION_DOWN, px(x1), py(y1), down) })
        for (n in 1..steps) {
            delay(20)
            with { s, id -> s.touch(id, MotionEvent.ACTION_MOVE, px(x1 + (x2 - x1) * n / steps), py(y1 + (y2 - y1) * n / steps), down) }
        }
        with { s, id -> s.touch(id, MotionEvent.ACTION_UP, px(x2), py(y2), down) }
    }

    /** A finger on the viewer: the user taking over. */
    suspend fun userGesture(x1: Int, y1: Int, x2: Int, y2: Int) {
        if (kotlin.math.abs(x2 - x1) < 15 && kotlin.math.abs(y2 - y1) < 15) tap(x1, y1, false) else swipe(x1, y1, x2, y2)
    }

    override suspend fun scroll(direction: Direction, area: Element?) {
        val cx = area?.x ?: 500
        val cy = area?.y ?: 500
        val dx = (area?.let { it.right - it.left } ?: 1000) * 3 / 10
        val dy = (area?.let { it.bottom - it.top } ?: 1000) * 3 / 10
        when (direction) {
            Direction.DOWN -> swipe(cx, cy + dy, cx, cy - dy)
            Direction.UP -> swipe(cx, cy - dy, cx, cy + dy)
            Direction.RIGHT -> swipe(cx + dx, cy, cx - dx, cy)
            Direction.LEFT -> swipe(cx - dx, cy, cx + dx, cy)
        }
    }

    private suspend fun press(code: Int, meta: Int = 0) {
        check(with { s, id -> s.key(id, KeyEvent.ACTION_DOWN, code, meta) && s.key(id, KeyEvent.ACTION_UP, code, meta) })
    }

    override suspend fun typeText(element: Element?, text: String) {
        if (element != null) { tap(element.x, element.y, false); delay(300) }
        // Select what is there, so the new text replaces it.
        press(KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        check(with { s, id -> s.typeText(id, text) })
    }

    override suspend fun key(key: Key) = when (key) {
        Key.BACK -> press(KeyEvent.KEYCODE_BACK)
        Key.ENTER -> press(KeyEvent.KEYCODE_ENTER)
        else -> throw DeviceException("A virtual display has no ${key.name.lowercase()} key. Open an app instead.")
    }

    /** Removes the display. Apps keep their data. */
    suspend fun close() = lock.withLock {
        val current = service
        val id = displayId
        service = null
        displayId = -1
        withContext(Dispatchers.IO) {
            if (current != null && id >= 0) runCatching { current.release(id) }
            reader?.close()
            reader = null
        }
        latest.value = null
    }
}
