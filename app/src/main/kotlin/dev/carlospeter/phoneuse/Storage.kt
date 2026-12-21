package dev.carlospeter.phoneuse

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import dev.carlospeter.phoneuse.core.ToolException
import java.io.File

/** The phone's shared storage. Other apps' private data is closed to every app by Android. */
object Storage {
    fun allowed(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    private val top: File get() = Environment.getExternalStorageDirectory()

    /** A path relative to shared storage, or an absolute one under /sdcard or /storage. */
    fun resolve(path: String): File {
        val clean = path.trim().let { if (it == "/sdcard" || it.startsWith("/sdcard/")) top.path + it.removePrefix("/sdcard") else it }
        val file = (if (clean.startsWith("/")) File(clean) else File(top, clean)).canonicalFile
        val inside = listOf(top.canonicalPath, "/storage").any { file.path == it || file.path.startsWith("$it/") }
        if (!inside) throw ToolException("blocked", "Only shared storage is reachable")
        return file
    }

    fun isTop(file: File) = file == top.canonicalFile || file.path == "/storage"
}
