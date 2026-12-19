package dev.carlospeter.phoneuse

import android.app.NotificationManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.work.*
import dev.carlospeter.phoneuse.core.Update
import dev.carlospeter.phoneuse.core.Updates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Updates from the official GitHub releases. Nothing is installed without Android's own confirmation. */
object Updater {
    private fun open(url: String): HttpURLConnection {
        if (!url.startsWith("https://")) throw IOException("Only HTTPS downloads are allowed")
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "PhoneUse/${BuildConfig.VERSION_NAME}")
        }
    }

    /** Null when this version is the newest. */
    suspend fun check(): Update? = withContext(Dispatchers.IO) {
        val c = open(Updates.listUrl(BuildConfig.UPDATE_REPO))
        try {
            when (c.responseCode) {
                404 -> null
                200 -> Updates.parseList(c.inputStream.bufferedReader().readText(), BuildConfig.UPDATE_REPO, BuildConfig.VERSION_NAME.removeSuffix("-dev"))
                else -> throw IOException("GitHub answered ${c.responseCode}")
            }
        } finally {
            c.disconnect()
        }
    }

    private fun signers(info: PackageInfo?): Set<String> = info?.signingInfo?.apkContentsSigners.orEmpty()
        .map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()

    /** Downloads and checks the APK; throws with a readable reason when it cannot be trusted. */
    suspend fun download(context: Context, update: Update, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val file = File(folder, "PhoneUse-${update.tag.filter { it.isLetterOrDigit() || it in ".-" }}.apk")
        val c = open(update.apkUrl)
        try {
            if (c.responseCode != 200) throw IOException("Download failed (${c.responseCode})")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: update.size
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(65536)
                    var done = 0L
                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (done > 500_000_000) throw IOException("The file is far too large")
                        if (total > 0) progress((done.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        val pm = context.packageManager
        val apk = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)
        val mine = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        if (!Updates.mayInstall(context.packageName, apk?.packageName, signers(mine), signers(apk), BuildConfig.OFFICIAL_CERT)) {
            file.delete()
            throw IOException(
                "This download is not signed with the same official key as your installation, so it was deleted. " +
                    "Development builds and forks have to be updated by hand."
            )
        }
        file
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** A daily look for a new release, only while the user leaves it on. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val update = runCatching { Updater.check() }.getOrElse { return Result.retry() } ?: return Result.success()
        val context = applicationContext
        context.getSystemService(NotificationManager::class.java).notify(3,
            Notification.Builder(context, PhoneUseApp.CHANNEL_ATTENTION)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("PhoneUse ${update.version.major}.${update.version.minor}.${update.version.patch} is available")
                .setContentText("Open About to read the notes and install it.")
                .setContentIntent(PendingIntent.getActivity(context, 1,
                    Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, "about"),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).build())
        return Result.success()
    }

    companion object {
        fun schedule(context: Context, on: Boolean) {
            val work = WorkManager.getInstance(context)
            if (!on) { work.cancelUniqueWork("updates"); return }
            work.enqueueUniquePeriodicWork(
                "updates", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setInitialDelay(1, TimeUnit.HOURS).build()
            )
        }
    }
}
