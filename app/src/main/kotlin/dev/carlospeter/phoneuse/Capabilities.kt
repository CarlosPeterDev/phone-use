package dev.carlospeter.phoneuse

import android.app.ActivityManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import dev.carlospeter.phoneuse.adb.AdbLink
import dev.carlospeter.phoneuse.core.LinkState
import java.io.File
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

private fun state(status: String, detail: String = "") = if (detail.isEmpty()) mapOf("status" to status) else mapOf("status" to status, "detail" to detail)

private fun granted(ok: Boolean, how: String) = if (ok) state("available") else state("permission_required", how)

/** One value, or why it could not be read. */
private fun read(value: () -> Any?): Any? = runCatching(value).getOrElse { state("detection_failed", it.javaClass.simpleName) }

/** The size of the files under [root]. Links are not followed, so nothing outside is counted. */
private fun size(root: File): Long {
    if (!root.exists()) return 0
    var total = 0L
    Files.walkFileTree(root.toPath(), object : SimpleFileVisitor<java.nio.file.Path>() {
        override fun visitFile(file: java.nio.file.Path, attrs: BasicFileAttributes): FileVisitResult {
            if (attrs.isRegularFile) total += attrs.size()
            return FileVisitResult.CONTINUE
        }
        override fun visitFileFailed(file: java.nio.file.Path, exc: java.io.IOException) = FileVisitResult.CONTINUE
    })
    return total
}

/** Phone Use's own footprint, part by part. */
private fun footprint(context: android.content.Context): Map<String, Any?> {
    val info = context.applicationInfo
    val linux = File(context.filesDir, "linux")
    return linkedMapOf(
        "apk_bytes" to (listOf(info.sourceDir) + info.splitSourceDirs.orEmpty()).sumOf { File(it).length() },
        "native_libraries_bytes" to size(File(info.nativeLibraryDir)),
        "linux_sandbox_bytes" to size(linux),
        "linux_pip_cache_bytes" to size(File(linux, "root/.cache/pip")),
        "linux_apk_cache_bytes" to size(File(linux, "var/cache/apk")),
        "other_app_data_bytes" to size(context.dataDir) - size(linux) - size(context.cacheDir),
        "cache_bytes" to size(context.cacheDir),
        "note" to "The sandbox starts as a minimal Alpine system; anything more was added inside it (apk add, pip). " +
            "pip cache purge and apk cache clean free its caches."
    )
}

/** What this phone can do right now, worked out at the time of asking, so it is never stale. */
internal fun DeviceTools.capabilities(): Map<String, Any?> {
    val adb = adbStatus()
    fun link(vararg needed: Pair<Boolean, String>): Map<String, String> {
        val missing = needed.filterNot { it.first }.joinToString { it.second }
        return when {
            Build.VERSION.SDK_INT < 30 -> state("unsupported_android_version", "Needs Android 11")
            missing.isNotEmpty() -> state("permission_required", "The owner switches on: $missing")
            adb != "paired" -> state("connection_required", "Wireless debugging is $adb")
            AdbLink.linkState in listOf(LinkState.RETRY_WAIT, LinkState.NETWORK_UNAVAILABLE, LinkState.AUTHENTICATION_FAILED) ->
                state("connection_required", AdbLink.linkText())
            AdbLink.linkState == LinkState.CONNECTED -> state("available", "Connected")
            else -> state("available", "Paired; not connected yet, so a command may still fail")
        }
    }
    val full = app.config.fullControl to "Full control"
    val allowed = app.config.adbAccess to "Let the AI use Wireless debugging"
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
        "phone_use_storage" to read { footprint(context) },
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
            "adb_fixed_queries" to link(full, allowed),
            "adb_shell" to link(full, allowed, app.config.adbShell to "Free shell commands"),
            "virtual_display" to (app.virtual.unavailableReason()?.let { state("unavailable", it) } ?: state("available")),
            "root" to state("unavailable", "Phone Use does not use root")
        ),
        "session" to mapOf("running" to BridgeService.state.value.running, "paused" to BridgeService.state.value.paused,
            "transport" to "MCP Streamable HTTP (JSON replies, no server streaming)")
    )
}
