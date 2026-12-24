package dev.carlospeter.phoneuse

import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * A small window on top of whatever the owner is doing, showing the virtual display while it is in use. The owner can
 * watch, touch, move, shrink or close it. Closing hides only the window: the display and the AI's work go on.
 * It belongs to the accessibility service, so it appears with Phone Use's own app closed and needs no extra permission.
 */
class FloatingScreen(private val service: ScreenService) {
    private val app get() = service.application as App
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val touches = Executors.newSingleThreadExecutor()
    private val windows = service.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var picture: ImageView? = null
    private var frames: Job? = null
    private var small = true
    private var folded = false
    private var taken = 0

    fun start() {
        scope.launch {
            combine(app.virtual.live, app.virtual.windowHidden, shown) { live, hidden, _ -> live && !hidden }
                .collectLatest { if (it && app.config.floatingWindow) show() else hide() }
        }
    }

    fun stop() {
        scope.cancel()
        main.post { hide() }
        touches.shutdown()
    }

    /** Out of the way while the AI touches or photographs the phone's own screen. Call from a worker thread. */
    fun away(gone: Boolean) {
        val done = CountDownLatch(1)
        var changed = false
        main.post {
            taken = maxOf(0, taken + if (gone) 1 else -1)
            val view = root
            val layout = params
            if (view != null && layout != null) {
                view.visibility = if (taken > 0) View.INVISIBLE else View.VISIBLE
                layout.flags = if (taken > 0) layout.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    else layout.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                runCatching { windows.updateViewLayout(view, layout) }
                changed = true
            }
            done.countDown()
        }
        done.await(2, TimeUnit.SECONDS)
        // Give Android a moment to apply it before the screen is used.
        if (gone && changed) SystemClock.sleep(150)
    }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()

    private fun width(): Int {
        val metrics = service.resources.displayMetrics
        val wide = minOf(metrics.widthPixels * if (small) 45 / 100f else 75 / 100f, dp(if (small) 200 else 340).toFloat())
        // Never taller than most of the phone's screen, also when it is held sideways.
        val tall = metrics.heightPixels * 0.66f * app.virtual.width / app.virtual.height
        return minOf(wide, tall).toInt()
    }

    private fun label(text: String, size: Float, action: (() -> Unit)? = null) = TextView(service).apply {
        this.text = text
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(8), dp(10), dp(8))
        minWidth = dp(40)
        if (action != null) {
            contentDescription = text
            setOnClickListener { action() }
        }
    }

    private fun show() {
        if (root != null) return
        val screen = app.virtual
        val view = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            // The phone's direction, not the app's language: the picture must not be mirrored.
            layoutDirection = if (Ui.arabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable().apply { setColor(Color.rgb(22, 25, 44)); cornerRadius = dp(16).toFloat(); setStroke(dp(2), Color.rgb(140, 155, 255)) }
            setPadding(dp(4), dp(2), dp(4), dp(4))
        }
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.LEFT; x = dp(12); y = dp(90) }

        val bar = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val title = label(tr("AI screen"), 13f)
        title.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        drag(title, view, layout)
        bar.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(label(if (folded) "▢" else "—", 16f) { folded = !folded; rebuild() }.apply { contentDescription = tr("Fold window") })
        bar.addView(label("✕", 16f) { screen.windowHidden.value = true }.apply { contentDescription = tr("Close window") })
        view.addView(bar, LinearLayout.LayoutParams(width(), LinearLayout.LayoutParams.WRAP_CONTENT))

        if (!folded) {
            val image = ImageView(service).apply { scaleType = ImageView.ScaleType.FIT_XY; setBackgroundColor(Color.BLACK) }
            touch(image)
            view.addView(image, LinearLayout.LayoutParams(width(), width() * screen.height / screen.width))
            picture = image
            val keys = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL }
            keys.addView(label(tr("Back"), 13f) { send { screen.press(android.view.KeyEvent.KEYCODE_BACK) } }, LinearLayout.LayoutParams(0, -2, 1f))
            keys.addView(label(tr(if (small) "Bigger" else "Smaller"), 13f) { small = !small; rebuild() }, LinearLayout.LayoutParams(0, -2, 1f))
            view.addView(keys, LinearLayout.LayoutParams(width(), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        if (runCatching { windows.addView(view, layout) }.isFailure) return
        root = view
        params = layout
        frames = scope.launch { screen.frames.collectLatest { frame -> frame?.let { picture?.setImageBitmap(it) } } }
    }

    private fun hide() {
        frames?.cancel()
        frames = null
        root?.let { runCatching { windows.removeView(it) } }
        root = null
        params = null
        picture = null
    }

    private fun rebuild() {
        val x = params?.x
        val y = params?.y
        hide()
        show()
        val view = root ?: return
        params?.let {
            if (x != null && y != null) { it.x = x; it.y = y }
            runCatching { windows.updateViewLayout(view, it) }
        }
    }

    private fun drag(handle: View, view: View, layout: WindowManager.LayoutParams) {
        var startX = 0f
        var startY = 0f
        var x = 0
        var y = 0
        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = event.rawX; startY = event.rawY; x = layout.x; y = layout.y }
                MotionEvent.ACTION_MOVE -> {
                    val metrics = service.resources.displayMetrics
                    layout.x = (x + event.rawX - startX).toInt().coerceIn(0, maxOf(0, metrics.widthPixels - view.width))
                    layout.y = (y + event.rawY - startY).toInt().coerceIn(0, maxOf(0, metrics.heightPixels - dp(60)))
                    runCatching { windows.updateViewLayout(view, layout) }
                }
            }
            true
        }
    }

    /** A tap, long press or swipe on the picture becomes the same on the virtual display. */
    private fun touch(image: ImageView) {
        var x = 0f
        var y = 0f
        var at = 0L
        image.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x = event.x; y = event.y; at = event.eventTime }
                MotionEvent.ACTION_UP -> {
                    val screen = app.virtual
                    val sx = screen.width.toFloat() / view.width
                    val sy = screen.height.toFloat() / view.height
                    val slop = ViewConfiguration.get(service).scaledTouchSlop
                    val moved = abs(event.x - x) > slop || abs(event.y - y) > slop
                    val ax = x * sx
                    val ay = y * sy
                    val bx = if (moved) event.x.coerceIn(0f, view.width - 1f) * sx else ax
                    val by = if (moved) event.y.coerceIn(0f, view.height - 1f) * sy else ay
                    val hold = if (!moved && event.eventTime - at >= ViewConfiguration.getLongPressTimeout()) 800L else 60L
                    send { screen.touch(ax, ay, bx, by, hold) }
                }
            }
            true
        }
    }

    private fun send(work: () -> Unit) {
        if (!touches.isShutdown) touches.execute { runCatching(work) }
    }

    /** Where the window is, for the emulator test: left, top, width, height, or null when there is none. */
    fun bounds(): IntArray? = root?.let { view ->
        val at = IntArray(2).also(view::getLocationOnScreen)
        intArrayOf(at[0], at[1], view.width, view.height)
    }

    companion object {
        /** Bumped when the owner changes whether the window is wanted. */
        val shown = kotlinx.coroutines.flow.MutableStateFlow(0)
    }
}
