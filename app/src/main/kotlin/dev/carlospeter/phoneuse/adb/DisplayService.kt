package dev.carlospeter.phoneuse.adb

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.ActivityManager
import android.content.AttributionSource
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.input.InputManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import androidx.annotation.Keep
import kotlin.system.exitProcess

private const val TAG = "PhoneUseDisplay"
/** WindowManager.DISPLAY_IME_POLICY_HIDE. */
private const val IME_HIDDEN = 2

/** Phone Use itself, Android's permission dialogs, installers and the key chain are never touched. */
internal fun isProtected(app: String, ownPackage: String) =
    app == ownPackage || app.endsWith(".permissioncontroller") || app.endsWith(".packageinstaller") || app == "com.android.keychain"

/**
 * Runs in a separate process with the shell identity. It only answers PhoneUse, only touches displays it
 * created, and never types into PhoneUse's own screens or Android's permission and install screens.
 * Adapted from Nexus Vision OS.
 */
@Keep
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi", "WrongConstant")
class DisplayService(private val context: Context, private val ownPackage: String) : IDisplayService.Stub() {
    private val displays = HashMap<Int, VirtualDisplay>()
    private val ownerUid = context.packageManager.getApplicationInfo(ownPackage, 0).uid
    private val touching = HashSet<Int>()

    private fun checkCaller() {
        if (Binder.getCallingUid() != ownerUid) throw SecurityException("Only PhoneUse may use this service")
    }

    private fun owned(displayId: Int) {
        if (displayId !in displays) throw SecurityException("Not a PhoneUse display")
    }

    private fun <T> asShell(work: () -> T): T {
        val token = Binder.clearCallingIdentity()
        try { return work() } finally { Binder.restoreCallingIdentity(token) }
    }

    @TargetApi(31)
    private class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName() = "com.android.shell"
        override fun getOpPackageName() = "com.android.shell"
        override fun getAttributionSource(): AttributionSource =
            AttributionSource.Builder(Process.myUid()).setPackageName("com.android.shell").build()
    }

    private val manager: DisplayManager by lazy {
        DisplayManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(ShellContext(context))
    }

    private val clipboard: ClipboardManager by lazy {
        val thread = HandlerThread("phoneuse-clipboard").apply { start() }
        ClipboardManager::class.java.getDeclaredConstructor(Context::class.java, Handler::class.java)
            .apply { isAccessible = true }.newInstance(ShellContext(context), Handler(thread.looper))
    }

    @Synchronized
    override fun create(surface: Surface, width: Int, height: Int, dpi: Int): Int {
        checkCaller()
        require(width in 200..2400 && height in 200..2400 && dpi in 120..480) { "Unsupported display size" }
        return asShell {
            // Hidden DisplayManager flags, with the values AOSP gives them.
            val basic = 1 or (1 shl 1) or (1 shl 3) or (1 shl 6) or (1 shl 8)
            var trusted = basic or (1 shl 10) or (1 shl 11) or (1 shl 12)
            if (Build.VERSION.SDK_INT >= 34) trusted = trusted or (1 shl 14)
            fun make(flags: Int) = manager.createVirtualDisplay("phoneuse", width, height, dpi, surface, flags)
            val display = checkNotNull(
                // Android 12 refuses a trusted display to the shell; the plain one works with limits.
                try { make(trusted) } catch (e: SecurityException) { make(basic) }
            ) { "Android did not create the display" }
            display.display.displayId.also { displays[it] = display }
        }
    }

    @Synchronized
    override fun hideKeyboard(displayId: Int): Boolean {
        checkCaller()
        owned(displayId)
        return asShell {
            runCatching {
                val windows = checkNotNull(Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowManagerService").invoke(null))
                val integer = Int::class.javaPrimitiveType
                windows.javaClass.getMethod("setDisplayImePolicy", integer, integer).invoke(windows, displayId, IME_HIDDEN)
                true
            }.getOrDefault(false)
        }
    }

    @Suppress("DEPRECATION")
    private fun frontPackage(displayId: Int): String? = runCatching {
        context.getSystemService(ActivityManager::class.java).getRunningTasks(40)
            .firstOrNull { it.javaClass.getField("displayId").getInt(it) == displayId }?.topActivity?.packageName
    }.onFailure { Log.w(TAG, "Cannot read the front app", it) }.getOrNull()

    @Synchronized
    override fun front(displayId: Int): String {
        checkCaller()
        owned(displayId)
        return asShell { frontPackage(displayId) ?: "" }
    }

    @Suppress("DEPRECATION")
    @Synchronized
    override fun apps(displayId: Int): String {
        checkCaller()
        owned(displayId)
        return asShell {
            runCatching {
                context.getSystemService(ActivityManager::class.java).getRunningTasks(40)
                    .filter { it.javaClass.getField("displayId").getInt(it) == displayId }
                    // The app that was opened, not whichever other app's page it is showing now.
                    .mapNotNull { (it.baseActivity ?: it.topActivity)?.packageName }.distinct()
                    .filterNot { isProtected(it, ownPackage) }.joinToString("\n")
            }.getOrDefault("")
        }
    }

    override fun launch(displayId: Int, packageName: String): String {
        checkCaller()
        synchronized(this) { owned(displayId) }
        if (isProtected(packageName, ownPackage)) return "that app is protected"
        return asShell {
            // The screen to open comes from Android's package manager, never from the caller.
            val component = context.packageManager.getLaunchIntentForPackage(packageName)?.component
            if (component == null) "it has no launcher screen" else {
                val process = ProcessBuilder(
                    "/system/bin/am", "start", "-W", "--display", displayId.toString(),
                    "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-n", component.flattenToString()
                ).redirectErrorStream(true).start()
                val output = process.inputStream.bufferedReader().readText()
                process.waitFor()
                if (output.contains("Status: ok")) "" else "Android refused"
            }
        }
    }

    private fun mayType(displayId: Int): Boolean {
        val front = frontPackage(displayId) ?: return false
        return !isProtected(front, ownPackage)
    }

    private val inject by lazy {
        InputManager::class.java.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
    }

    private fun send(event: InputEvent, displayId: Int): Boolean {
        event.javaClass.getMethod("setDisplayId", Int::class.javaPrimitiveType).invoke(event, displayId)
        return inject.invoke(context.getSystemService(InputManager::class.java), event, 0) as Boolean
    }

    @Synchronized
    override fun touch(displayId: Int, action: Int, x: Float, y: Float, downTime: Long): Boolean {
        checkCaller()
        owned(displayId)
        require(x.isFinite() && y.isFinite())
        return asShell {
            when (action) {
                MotionEvent.ACTION_DOWN -> if (!mayType(displayId)) return@asShell false else touching.add(displayId)
                MotionEvent.ACTION_MOVE -> if (displayId !in touching) return@asShell false
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!touching.remove(displayId)) return@asShell false
                else -> return@asShell false
            }
            val finger = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
            val point = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f }
            val event = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), action, 1, arrayOf(finger), arrayOf(point),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
            )
            try { send(event, displayId) } finally { event.recycle() }
        }
    }

    private fun keyEvent(action: Int, code: Int, meta: Int): KeyEvent {
        val now = SystemClock.uptimeMillis()
        return KeyEvent(now, now, action, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
    }

    @Synchronized
    override fun key(displayId: Int, action: Int, keyCode: Int, metaState: Int): Boolean {
        checkCaller()
        owned(displayId)
        // Keys that act on the whole phone are never sent.
        if (keyCode == KeyEvent.KEYCODE_HOME || keyCode == KeyEvent.KEYCODE_POWER || keyCode == KeyEvent.KEYCODE_APP_SWITCH) return false
        return asShell { mayType(displayId) && send(keyEvent(action, keyCode, metaState), displayId) }
    }

    /** Pastes the text, since Android refuses injected key events for most languages. */
    @Synchronized
    override fun typeText(displayId: Int, text: String): Boolean {
        checkCaller()
        owned(displayId)
        require(text.length in 1..5000)
        return asShell {
            if (!mayType(displayId)) return@asShell false
            clipboard.setPrimaryClip(ClipData.newPlainText("phoneuse", text))
            val pasted = send(keyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PASTE, 0), displayId) &&
                send(keyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PASTE, 0), displayId)
            // The pasted text is not left on the clipboard.
            Thread { Thread.sleep(1500); runCatching { asShell { clipboard.clearPrimaryClip() } } }.start()
            pasted
        }
    }

    @Synchronized
    override fun release(displayId: Int) {
        checkCaller()
        touching.remove(displayId)
        asShell { displays.remove(displayId)?.release() }
    }

    override fun destroy() {
        synchronized(this) { displays.values.forEach { it.release() }; displays.clear() }
        exitProcess(0)
    }
}
