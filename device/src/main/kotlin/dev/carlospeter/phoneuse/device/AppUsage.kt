package dev.carlospeter.phoneuse.device

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Process
import android.os.storage.StorageManager
import dev.carlospeter.phoneuse.core.DeviceException
import dev.carlospeter.phoneuse.core.sizeText

/** How much storage each app uses. These are sizes only: another app's private files are never opened. */
object AppUsage {
    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }

    fun report(context: Context): String {
        if (!hasAccess(context)) throw DeviceException("Android shows storage per app only after you allow Usage access for PhoneUse. Open Files and tap Allow usage access.")
        val stats = context.getSystemService(StorageStatsManager::class.java)
        val rows = installedApps(context).mapNotNull { app ->
            runCatching { stats.queryStatsForPackage(StorageManager.UUID_DEFAULT, app.packageName, Process.myUserHandle()) }.getOrNull()?.let { s ->
                Triple(app, s.appBytes + s.dataBytes, "app ${sizeText(s.appBytes)}, data ${sizeText(s.dataBytes)}, cache ${sizeText(s.cacheBytes)}")
            }
        }.sortedByDescending { it.second }
        if (rows.isEmpty()) throw DeviceException("Android gave no storage figures.")
        return "Apps with a launcher icon, largest first. Only sizes are shown; private app data cannot be opened.\n" +
            rows.take(40).joinToString("\n") { (a, total, detail) -> "${a.label} (${a.packageName}): ${sizeText(total)} ($detail)" }
    }
}
