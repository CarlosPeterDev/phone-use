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
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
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
    private var dialog: View? = null
    private var floating: FloatingScreen? = null

    override fun onServiceConnected() {
        running.value = this
        val app = application as App
        app.config.accessibilityWasOn = true
        app.config.log("Screen control connected")
        floating = FloatingScreen(this).also { it.start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /**
     * The front window of the phone's own screen. While the virtual display is open, Android's "active window" can be
     * one on that display, which would make actions meant for the phone read or check the wrong screen.
     */
    fun root(): AccessibilityNodeInfo? {
        if (!(application as App).virtual.open) return rootInActiveWindow
        // [getWindows] lists the phone's own display only.
        val apps = windows
        // The floating window is Phone Use's own overlay, never what the AI is looking for.
        val front = apps.firstOrNull { it.isActive && it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            ?: apps.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.maxByOrNull { it.layer }
        return front?.root
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        remove()
        floating?.stop()
        floating = null
        running.value = null
        return super.onUnbind(intent)
    }

    /** Where the floating window is, or null. */
    fun floatingBounds() = floating?.bounds()

    /** Draws a stroke on the screen. Coordinates are pixels. */
    fun gesture(path: Path, durationMs: Long) = dispatch(listOf(GestureDescription.StrokeDescription(path, 0, durationMs)))

    /** Holds at [from] until Android picks the item up, then moves it to [to] without lifting. */
    fun drag(fromX: Float, fromY: Float, toX: Float, toY: Float, holdMs: Long, moveMs: Long) {
        val hold = GestureDescription.StrokeDescription(Path().apply { moveTo(fromX, fromY); lineTo(fromX + 1, fromY) }, 0, holdMs, true)
        dispatch(listOf(hold))
        dispatch(listOf(hold.continueStroke(Path().apply { moveTo(fromX + 1, fromY); lineTo(toX, toY) }, 0, moveMs, false)))
    }

    /** Several strokes at once or one after another, as their start times say. */
    fun dispatch(strokes: List<GestureDescription.StrokeDescription>) = withoutFloating { perform(strokes) }

    /** The floating window is taken out of the way, so a touch or a screenshot meant for the phone never meets it. */
    private fun <T> withoutFloating(work: () -> T): T {
        val window = floating ?: return work()
        window.away(true)
        try {
            return work()
        } finally {
            window.away(false)
        }
    }

    private fun perform(strokes: List<GestureDescription.StrokeDescription>) {
        val done = CountDownLatch(1)
        var completed = false
        val gesture = GestureDescription.Builder().apply { strokes.forEach(::addStroke) }.build()
        val durationMs = strokes.maxOf { it.startTime + it.duration }
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { completed = true; done.countDown() }
            override fun onCancelled(d: GestureDescription?) { done.countDown() }
        }, main)
        if (!accepted || !done.await(durationMs + 3000, TimeUnit.MILLISECONDS) || !completed) {
            throw ToolException("gesture_failed", "Android did not perform the touch")
        }
    }

    /** A JPEG, base64 encoded, with the long side at most 1280 pixels. */
    fun capture(): String = withoutFloating { shoot() }

    private fun shoot(): String {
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

    /** True when a pixel lies on the approval dialog, which the AI must never press. */
    fun onOverlay(x: Int, y: Int): Boolean = listOfNotNull(dialog).any { v ->
        val at = IntArray(2).also(v::getLocationOnScreen)
        Rect(at[0], at[1], at[0] + v.width, at[1] + v.height).contains(x, y)
    }

    enum class Answer { DENY, ONCE, ALWAYS, NEVER }

    /**
     * Asks the owner on the phone. No answer within 15 seconds means no. [always] names the kind of action
     * that "Always allow" or "Never allow" would cover. Call from a worker thread.
     */
    fun confirm(question: String, always: String): Answer {
        val done = CountDownLatch(1)
        var answer = Answer.DENY
        main.post {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(20), dp(20), dp(20))
                background = GradientDrawable().apply { setColor(Color.rgb(22, 25, 44)); cornerRadius = dp(20).toFloat() }
                addView(TextView(context).apply { text = tr("The AI wants to:"); setTextColor(Color.LTGRAY); textSize = 14f })
                addView(TextView(context).apply { text = question; setTextColor(Color.WHITE); textSize = 18f; setPadding(0, dp(8), 0, dp(16)) })
                fun next() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
                addView(button(tr("Allow once"), Color.rgb(90, 105, 230)) { answer = Answer.ONCE; done.countDown() })
                addView(button(tr("Always allow"), Color.rgb(35, 120, 100)) { answer = Answer.ALWAYS; done.countDown() }, next())
                addView(button(tr("Deny"), Color.rgb(70, 74, 100)) { done.countDown() }, next())
                addView(button(tr("Never allow"), Color.rgb(120, 55, 70)) { answer = Answer.NEVER; done.countDown() }, next())
                addView(TextView(context).apply {
                    text = tr("Always and Never cover: %s. You can change it in Settings.", always)
                    setTextColor(Color.LTGRAY); textSize = 12f; setPadding(0, dp(12), 0, 0)
                })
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
        return answer
    }

    private fun remove() {
        dialog?.let { runCatching { windows_.removeView(it) } }
        dialog = null
    }

    companion object {
        val running = MutableStateFlow<ScreenService?>(null)
    }
}
