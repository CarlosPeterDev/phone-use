package dev.carlospeter.phoneuse.device

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.util.Base64
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import dev.carlospeter.phoneuse.core.DeviceException
import dev.carlospeter.phoneuse.core.Image
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/**
 * The accessibility service the user turns on for real screen mode. It does nothing on its own: it has
 * no event handling, and is only called by a running task.
 */
class ScreenService : AccessibilityService() {
    private var overlay: LinearLayout? = null

    override fun onServiceConnected() {
        instance.value = this
        android.util.Log.i("PhoneUse", "screen control connected in process ${android.os.Process.myPid()}")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        android.util.Log.i("PhoneUse", "screen control disconnected")
        hideControls()
        instance.value = null
        return super.onUnbind(intent)
    }

    suspend fun gesture(path: Path, durationMs: Long) {
        val done = suspendCancellableCoroutine { c ->
            val gesture = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, durationMs)).build()
            val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) = c.resume(true)
                override fun onCancelled(d: GestureDescription?) = c.resume(false)
            }, null)
            if (!accepted) c.resume(false)
        }
        if (!done) throw DeviceException("Android did not perform the touch.")
    }

    suspend fun capture(): Image = suspendCancellableCoroutine { c ->
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(shot: ScreenshotResult) {
                val buffer = shot.hardwareBuffer
                val bitmap = Bitmap.wrapHardwareBuffer(buffer, shot.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                buffer.close()
                c.resumeWith(runCatching { jpeg(bitmap ?: throw DeviceException("The screenshot was empty.")) })
            }

            override fun onFailure(code: Int) {
                c.resumeWith(Result.failure(DeviceException(
                    if (code == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) "This screen is protected and cannot be captured."
                    else "Android refused the screenshot (code $code). Try again in a moment."
                )))
            }
        })
    }

    /** The field to type into: the one at the given centre, else the focused one. */
    fun field(centreX: Int?, centreY: Int?): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        if (centreX == null || centreY == null) return root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        fun find(n: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
            if (depth > 40) return null
            for (i in 0 until n.childCount) find(n.getChild(i) ?: continue, depth + 1)?.let { return it }
            val r = android.graphics.Rect().also(n::getBoundsInScreen)
            return n.takeIf { it.isEditable && r.contains(centreX, centreY) }
        }
        return find(root, 0)
    }

    /** A small Pause and Stop bar shown over other apps while a task works on the screen. */
    fun showControls(onPause: () -> Unit, onStop: () -> Unit) {
        if (overlay != null) return
        val bar = LinearLayout(this).apply {
            background = GradientDrawable().apply { setColor(Color.argb(230, 20, 22, 40)); cornerRadius = 100f }
            fun button(label: String, action: () -> Unit) = TextView(context).apply {
                text = label
                textSize = 14f
                setTextColor(Color.WHITE)
                setPadding(44, 24, 44, 24)
                setOnClickListener { action() }
            }
            addView(button("● PhoneUse") {})
            addView(button("Pause", onPause))
            addView(button("Stop", onStop))
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = 8 }
        getSystemService(WindowManager::class.java).addView(bar, params)
        overlay = bar
    }

    fun hideControls() {
        overlay?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        overlay = null
    }

    /** Hidden while looking, so the bar is neither read nor captured. */
    fun controlsVisible(visible: Boolean) {
        overlay?.visibility = if (visible) android.view.View.VISIBLE else android.view.View.INVISIBLE
    }

    companion object {
        private val instance = MutableStateFlow<ScreenService?>(null)
        val running: StateFlow<ScreenService?> = instance
        val current get() = instance.value
    }
}

/** Scaled so the long side is at most 1280 pixels, as a JPEG. */
internal fun jpeg(source: Bitmap): Image {
    val scale = minOf(1f, 1280f / maxOf(source.width, source.height))
    val bitmap = if (scale < 1f) Bitmap.createScaledBitmap(source, (source.width * scale).toInt(), (source.height * scale).toInt(), true) else source
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 75, out)
    return Image(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
}
