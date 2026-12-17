package dev.carlospeter.phoneuse.device.adb

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.annotation.Keep
import kotlin.system.exitProcess

private const val TAG = "PhoneUseDisplay"

/**
 * The start of the helper process: `app_process` runs it as `shell` from PhoneUse's own APK. It offers
 * [DisplayService] to PhoneUse alone and exits when PhoneUse's process ends.
 */
@Keep
object ServerMain {
    @JvmStatic
    @Keep
    fun main(args: Array<String>) {
        try {
            check(Process.myUid() == SHELL_UID) { "Refusing to run as uid ${Process.myUid()}" }
            val (token, userId, ownPackage) = args
            @Suppress("DEPRECATION")
            Looper.prepareMainLooper()
            val service = DisplayService(ownContext(ownPackage), ownPackage)
            val lifeline = deliver("$ownPackage.helper", token, userId.toInt(), service)
            lifeline.linkToDeath({ service.destroy() }, 0)
            Log.i(TAG, "helper running")
            Looper.loop()
        } catch (e: Throwable) {
            Log.e(TAG, "helper failed", e)
        }
        exitProcess(1)
    }

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun ownContext(ownPackage: String): Context {
        val type = Class.forName("android.app.ActivityThread")
        val thread = type.getMethod("systemMain").invoke(null)
        val system = type.getMethod("getSystemContext").invoke(thread) as Context
        return system.createPackageContext(ownPackage, Context.CONTEXT_IGNORE_SECURITY)
    }

    /** Calls the app's provider the way `adb shell content call` does, which plain intents cannot. */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "NewApi")
    private fun deliver(authority: String, token: String, userId: Int, helper: Binder): IBinder {
        val manager = checkNotNull(Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null))
        val integer = Int::class.javaPrimitiveType
        val keep = Binder()
        val holder = checkNotNull(
            manager.javaClass.getMethod("getContentProviderExternal", String::class.java, integer, IBinder::class.java, String::class.java)
                .invoke(manager, authority, userId, keep, "phoneuse")
        ) { "PhoneUse is not reachable" }
        try {
            val provider = checkNotNull(holder.javaClass.getField("provider").get(holder)) { "PhoneUse is not running" }
            val call = Class.forName("android.content.IContentProvider").methods.first {
                it.name == "call" && it.parameterTypes.size == 5 && it.parameterTypes[0] == AttributionSource::class.java
            }
            val source = AttributionSource.Builder(Process.myUid()).setPackageName("com.android.shell").build()
            val extras = Bundle().apply { putBinder("helper", helper) }
            val reply = call.invoke(provider, source, authority, "helper", token, extras) as Bundle?
            return checkNotNull(reply?.getBinder("lifeline")) { "PhoneUse did not accept the helper" }
        } finally {
            manager.javaClass.getMethod("removeContentProviderExternalAsUser", String::class.java, IBinder::class.java, integer)
                .invoke(manager, authority, keep, userId)
        }
    }
}
