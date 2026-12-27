package dev.carlospeter.phoneuse

import android.app.ActivityManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs

private fun state(status: String, detail: String = "") = if (detail.isEmpty()) mapOf("status" to status) else mapOf("status" to status, "detail" to detail)

private fun granted(ok: Boolean, how: String) = if (ok) state("available") else state("permission_required", how)

/** One value, or why it could not be read. */
private fun read(value: () -> Any?): Any? = runCatching(value).getOrElse { state("detection_failed", it.javaClass.simpleName) }

/** What this phone can do right now, worked out at the time of asking, so it is never stale. */
internal fun DeviceTools.capabilities(): Map<String, Any?> {
    val adb = adbStatus()
    fun link(owner: Boolean, how: String) = when {
        Build.VERSION.SDK_INT < 30 -> state("unsupported_android_version", "Needs Android 11")
        !owner -> state("permission_required", how)
        adb != "paired" -> state("connection_required", "Wireless debugging is $adb")
        else -> state("available", "Paired and switched on; the connection is made when a command runs")
    }
    return linkedMapOf(
        "android" to mapOf("version" to Build.VERSION.RELEASE, "sdk" to Build.VERSION.SDK_INT, "manufacturer" to Build.MANUFACTURER,
            "model" to Build.MODEL, "abis" to Build.SUPPORTED_ABIS.toList()),
        "memory" to read {
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
            mapOf("total_bytes" to info.totalMem, "available_bytes" to info.availMem, "low" to info.lowMemory)
        },
        "storage" to read {
            val shared = StatFs(Environment.getExternalStorageDirectory().path)
            val private = StatFs(context.filesDir.path)
            mapOf("shared_total_bytes" to shared.totalBytes, "shared_free_bytes" to shared.availableBytes,
                "phone_use_private_free_bytes" to private.availableBytes, "other_apps_private_data" to state("restricted_by_android", "Not readable without root"))
        },
        "battery" to read {
            val battery = context.getSystemService(BatteryManager::class.java)
            mapOf("percent" to battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY), "charging" to battery.isCharging)
        },
        "network" to read {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val network = manager.getNetworkCapabilities(manager.activeNetwork)
            mapOf("connected" to (network != null), "wifi" to (network?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true),
                "validated" to (network?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true))
        },
        "capabilities" to linkedMapOf(
            "screen_control" to granted(hasService(), "Accessibility settings"),
            "screenshot" to if (Build.VERSION.SDK_INT < 30) state("unsupported_android_version", "Needs Android 11") else granted(screenshotsAllowed() && hasService(), "Allow screenshots and screen control"),
            "shared_files" to granted(app.config.fullControl && Storage.allowed(context), "Full control and All files access"),
            "picked_folders" to Places.list(context).let { if (it.isEmpty()) state("permission_required", "The owner picks a folder on the Phone status screen") else granted(app.config.fullControl, "Full control") },
            "install_apps" to granted(hasService() && app.config.fullControl && Storage.allowed(context) && context.packageManager.canRequestPackageInstalls(),
                "Screen control, Full control, All files access and Install unknown apps; Android still asks each time"),
            "notifications" to granted(PhoneNotifications.allowed(context), "Notification access"),
            "linux" to read {
                val libraries = context.applicationInfo.nativeLibraryDir
                if (!java.io.File(libraries, "libproot.so").exists()) state("unavailable", "No Linux system for this processor")
                else granted(app.config.fullControl, "Full control")
            },
            "adb_fixed_queries" to link(app.config.adbAccess && app.config.fullControl, "Full control and Let the AI use it"),
            "adb_shell" to link(app.config.adbAccess && app.config.fullControl && app.config.adbShell, "Full control, Let the AI use it, and Free shell commands"),
            "virtual_display" to (app.virtual.unavailableReason()?.let { state("unavailable", it) } ?: state("available")),
            "root" to state("unavailable", "Phone Use does not use root")
        ),
        "session" to mapOf("running" to BridgeService.state.value.running, "paused" to BridgeService.state.value.paused,
            "transport" to "MCP Streamable HTTP (JSON replies, no server streaming)")
    )
}
