package dev.carlospeter.phoneuse.device

import android.content.Context
import android.content.Intent
import dev.carlospeter.phoneuse.core.AppInfo

/** Apps with a launcher icon. */
fun installedApps(context: Context): List<AppInfo> {
    val pm = context.packageManager
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}
