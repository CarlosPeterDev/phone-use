package dev.carlospeter.phoneuse

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import dev.carlospeter.phoneuse.core.DeviceProfile
import dev.carlospeter.phoneuse.core.LocalModel
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Measures this phone and downloads model files into the app's private storage. */
object LocalModelStore {
    fun scan(context: Context): DeviceProfile {
        val info = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val stat = StatFs(context.filesDir.path)
        val chip = if (Build.VERSION.SDK_INT >= 31) listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL).filter { it.isNotBlank() && it != "unknown" }.joinToString(" ") else Build.HARDWARE
        return DeviceProfile(info.totalMem / (1 shl 20), stat.availableBytes / (1 shl 20), Runtime.getRuntime().availableProcessors(), Build.VERSION.SDK_INT, chip)
    }

    fun folder(context: Context) = File(context.filesDir, "models").apply { mkdirs() }
    fun file(context: Context, model: LocalModel) = File(folder(context), model.file)
    fun downloaded(context: Context, model: LocalModel) = file(context, model).let { it.isFile && it.length() > 1_000_000 && !File(it.path + ".part").exists() }
    fun delete(context: Context, model: LocalModel) { file(context, model).delete(); File(file(context, model).path + ".part").delete() }

    /** Downloads with resume. Only https, and a redirect may only go to another https address, never carrying credentials. */
    fun download(context: Context, model: LocalModel, progress: (Float) -> Unit, cancelled: () -> Boolean) {
        val target = file(context, model)
        val part = File(target.path + ".part")
        var url = URL(model.url)
        var have = if (part.isFile) part.length() else 0L
        repeat(6) {
            val c = url.openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 20_000; c.readTimeout = 60_000
                c.setRequestProperty("User-Agent", "PhoneUse/${BuildConfig.VERSION_NAME}")
                if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                val code = c.responseCode
                if (code in 301..308) {
                    val next = URL(url, c.getHeaderField("Location") ?: throw IOException("Redirect without a place"))
                    if (next.protocol != "https") throw IOException("The download tried to leave https.")
                    url = next
                    return@repeat
                }
                if (code == 401 || code == 403) throw IOException("The publisher requires accepting a licence first${if (model.gatedPage.isNotBlank()) ": ${model.gatedPage}" else ""}.")
                if (code != 200 && code != 206) throw IOException("Download failed ($code)")
                val resumed = code == 206
                if (!resumed) have = 0
                val total = have + c.contentLengthLong.coerceAtLeast(0)
                if (total in 1..1_000_000) throw IOException("That is not a model file (only $total bytes).")
                val free = StatFs(context.filesDir.path).availableBytes
                if (total > 0 && total - have > free - (200L shl 20)) throw IOException("Not enough free storage.")
                java.io.RandomAccessFile(part, "rw").use { out ->
                    out.seek(have)
                    c.inputStream.use { input ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            if (cancelled()) throw IOException("Cancelled. The part already downloaded is kept.")
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            have += n
                            if (total > 0) progress(have.toFloat() / total)
                        }
                    }
                }
                if (total > 0 && have < total) throw IOException("The download stopped early. Try again to continue.")
                if (!part.renameTo(target)) throw IOException("Could not save the model.")
                return
            } finally { c.disconnect() }
        }
        throw IOException("Too many redirects.")
    }
}
