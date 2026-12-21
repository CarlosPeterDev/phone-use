package dev.carlospeter.phoneuse

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import dev.carlospeter.phoneuse.core.ToolException
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The accessibility service the owner turns on. It has no event handling and only acts when a tool asks. */
class ScreenService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private var pill: View? = null
    private var dialog: View? = null

    override fun onServiceConnected() {
        running.value = this
        val app = application as App
        app.config.accessibilityWasOn = true
        app.config.log("Screen control connected")
        if (BridgeService.state.value.running) showPill()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        remove()
        running.value = null
        return super.onUnbind(intent)
    }

    /** Draws a stroke on the screen. Coordinates are pixels. */
    fun gesture(path: Path, durationMs: Long) {
        val done = CountDownLatch(1)
        var completed = false
        val gesture = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, durationMs)).build()
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { completed = true; done.countDown() }
            override fun onCancelled(d: GestureDescription?) { done.countDown() }
        }, main)
        if (!accepted || !done.await(durationMs + 3000, TimeUnit.MILLISECONDS) || !completed) {
            throw ToolException("gesture_failed", "Android did not perform the touch")
        }
    }

    /** A JPEG, base64 encoded, with the long side at most 1280 pixels. */
    fun capture(): String {
        if (android.os.Build.VERSION.SDK_INT < 30) throw ToolException("unsupported", "Screenshots need Android 11 or later")
        val done = CountDownLatch(1)
        var image: Bitmap? = null
        var error = 0
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(shot: ScreenshotResult) {
                val buffer = shot.hardwareBuffer
                image = Bitmap.wrapHardwareBuffer(buffer, shot.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                buffer.close()
                done.countDown()
            }

            override fun onFailure(code: Int) { error = code; done.countDown() }
        })
        done.await(8, TimeUnit.SECONDS)
        val source = image ?: throw ToolException("screenshot_failed", "Android refused the screenshot (code $error). Protected screens cannot be captured.")
        val scale = minOf(1f, 1280f / maxOf(source.width, source.height))
        val bitmap = if (scale < 1f) Bitmap.createScaledBitmap(source, (source.width * scale).toInt(), (source.height * scale).toInt(), true) else source
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun button(label: String, color: Int, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 16f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(18), dp(12), dp(18), dp(12))
        background = GradientDrawable().apply { setColor(color); cornerRadius = dp(24).toFloat() }
        setOnClickListener { action() }
    }

    private fun window(gravity: Int, y: Int, width: Int) = WindowManager.LayoutParams(
        width, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
    ).apply { this.gravity = gravity; this.y = y }

    private val windows_ get() = getSystemService(WindowManager::class.java)

    /** The visible sign that a session is running, with an immediate Stop. */
    fun showPill() = main.post {
        if (pill != null || running.value !== this) return@post
        val view = button("● Phone Use — Stop", Color.argb(230, 190, 50, 70)) { BridgeService.stop(this, "Stopped from the screen button") }
        view.textSize = 13f
        view.setPadding(dp(12), dp(6), dp(12), dp(6))
        runCatching { windows_.addView(view, window(Gravity.TOP or Gravity.END, dp(36), WindowManager.LayoutParams.WRAP_CONTENT)); pill = view }
    }.let {}

    fun hidePill() = main.post {
        pill?.let { runCatching { windows_.removeView(it) } }
        pill = null
    }.let {}

    /** True when a pixel lies on one of Phone Use's own overlays, which the AI must never press. */
    fun onOverlay(x: Int, y: Int): Boolean = listOfNotNull(pill, dialog).any { v ->
        val at = IntArray(2).also(v::getLocationOnScreen)
        Rect(at[0], at[1], at[0] + v.width, at[1] + v.height).contains(x, y)
    }

    /** Asks the owner on the phone. No answer within 15 seconds means no. Call from a worker thread. */
    fun confirm(question: String): Boolean {
        val done = CountDownLatch(1)
        var allowed = false
        main.post {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(20), dp(20), dp(20))
                background = GradientDrawable().apply { setColor(Color.rgb(22, 25, 44)); cornerRadius = dp(20).toFloat() }
                addView(TextView(context).apply { text = "The AI wants to:"; setTextColor(Color.LTGRAY); textSize = 14f })
                addView(TextView(context).apply { text = question; setTextColor(Color.WHITE); textSize = 18f; setPadding(0, dp(8), 0, dp(16)) })
                addView(button("Allow once", Color.rgb(90, 105, 230)) { allowed = true; done.countDown() })
                addView(button("Deny", Color.rgb(70, 74, 100)) { done.countDown() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            }
            runCatching { windows_.addView(card, window(Gravity.BOTTOM, dp(40), WindowManager.LayoutParams.MATCH_PARENT)); dialog = card }
                .onFailure { done.countDown() }
        }
        try {
            done.await(15, TimeUnit.SECONDS)
        } finally {
            main.post {
                dialog?.let { runCatching { windows_.removeView(it) } }
                dialog = null
            }
        }
        // Give the dialog time to leave before anything is touched.
        Thread.sleep(400)
        return allowed
    }

    private fun remove() {
        pill?.let { runCatching { windows_.removeView(it) } }
        dialog?.let { runCatching { windows_.removeView(it) } }
        pill = null
        dialog = null
    }

    companion object {
        val running = MutableStateFlow<ScreenService?>(null)
    }
}
