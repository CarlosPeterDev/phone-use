package dev.carlospeter.phoneuse

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.work.*
import dev.carlospeter.phoneuse.core.Json
import dev.carlospeter.phoneuse.core.Secrets
import dev.carlospeter.phoneuse.core.Update
import dev.carlospeter.phoneuse.core.Updates
import dev.carlospeter.phoneuse.core.Version
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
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

    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private fun folder(context: Context) = File(context.filesDir, "updates").apply { mkdirs() }

    /** A GitHub API reply, answered from the saved copy when nothing changed. Null when there is no release. */
    private fun get(context: Context, url: String, key: String): String? {
        val p = prefs(context)
        val c = open(url)
        p.getString("$key-etag", null)?.takeIf { p.contains(key) }?.let { c.setRequestProperty("If-None-Match", it) }
        return try {
            when (c.responseCode) {
                304 -> p.getString(key, null)
                200 -> c.inputStream.bufferedReader().readText().also {
                    p.edit().putString("$key-etag", c.getHeaderField("ETag")).putString(key, it).apply()
                }
                404 -> null.also { p.edit().remove(key).remove("$key-etag").apply() }
                403, 429 -> {
                    val reset = c.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()
                    val when_ = reset?.let { " after " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(it * 1000)) }.orEmpty()
                    throw IOException("GitHub's rate limit is used up. Try again later$when_.")
                }
                else -> throw IOException("GitHub answered ${c.responseCode}")
            }
        } finally {
            c.disconnect()
        }
    }

    private val current get() = BuildConfig.VERSION_NAME.removeSuffix("-dev")

    /** The newest stable release above this version, or null. Throws when GitHub cannot be asked. */
    fun check(context: Context): Update? {
        val latest = get(context, Updates.latestUrl(BuildConfig.UPDATE_REPO), "latest") ?: return null
        if (Updates.latest(latest, null, BuildConfig.UPDATE_REPO, current) == null) return null
        // Versions in between are extra; failing to list them must not hide the update.
        val list = runCatching { get(context, Updates.listUrl(BuildConfig.UPDATE_REPO), "list") }.getOrNull()
        return Updates.latest(latest, list, BuildConfig.UPDATE_REPO, current)
    }

    /** What the last successful check found, for showing at once and when offline. */
    fun remembered(context: Context): Update? = prefs(context).getString("latest", null)
        ?.let { Updates.latest(it, prefs(context).getString("list", null), BuildConfig.UPDATE_REPO, current) }

    /** The version of the downloaded update, or null when none is waiting. */
    fun pendingVersion(context: Context): String? =
        pending(context)?.let { context.packageManager.getPackageArchiveInfo(it.path, 0)?.versionName }

    /** The version whose installer was last opened, so the app can say whether it was installed. */
    fun installing(context: Context): String? = prefs(context).getString("installing", null)

    fun dismissed(context: Context): String? = prefs(context).getString("dismissed", null)

    /** "Later": do not interrupt about this release again. A newer one still will. */
    fun dismiss(context: Context, tag: String) = prefs(context).edit().putString("dismissed", tag).apply()

    /** True once for each release the background check has not yet announced or the owner put off. */
    internal fun announceOnce(context: Context, update: Update): Boolean {
        if (!Updates.shouldPrompt(update, dismissed(context)) || prefs(context).getString("announced", null) == update.tag) return false
        prefs(context).edit().putString("announced", update.tag).apply()
        return true
    }

    /** A downloaded, verified update waiting to be installed. */
    fun pending(context: Context): File? {
        val file = File(folder(context), "update.apk")
        if (!file.exists()) return null
        val apk = context.packageManager.getPackageArchiveInfo(file.path, 0) ?: run { file.delete(); return null }
        val mine = context.packageManager.getPackageInfo(context.packageName, 0)
        if (apk.longVersionCode < mine.longVersionCode || apk.versionName == mine.versionName) {
            file.delete()
            return null
        }
        return file
    }

    fun delete(context: Context) {
        folder(context).listFiles()?.forEach { it.delete() }
    }

    fun download(context: Context) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("download", ExistingWorkPolicy.KEEP, request)
    }

    private fun signers(info: PackageInfo?): Set<String> = info?.signingInfo?.apkContentsSigners.orEmpty()
        .map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()

    /** Downloads, resuming a partial file, then verifies checksum, package, signer and version. */
    internal fun fetch(context: Context, progress: (Int) -> Unit) {
        val update = check(context) ?: return
        val part = File(folder(context), "${update.tag.filter { it.isLetterOrDigit() || it == '.' || it == '-' }}.part")
        // A verified download that is waiting stays until the newer one has been verified too.
        folder(context).listFiles()?.filter { it != part && it.name.endsWith(".part") }?.forEach { it.delete() }
        if (folder(context).usableSpace < update.size - part.length() + 20_000_000) throw IOException("Not enough free storage for the update")
        val c = open(update.apkUrl)
        if (part.length() > 0) c.setRequestProperty("Range", "bytes=${part.length()}-")
        try {
            val code = c.responseCode
            if (code != 200 && code != 206 && code != 416) throw IOException("Download failed ($code)")
            if (code != 416) {
                RandomAccessFile(part, "rw").use { out ->
                    if (code == 206) out.seek(out.length()) else out.setLength(0)
                    val buffer = ByteArray(65536)
                    var shown = -1
                    c.inputStream.use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            if (out.filePointer > 500_000_000) throw IOException("The file is far too large")
                            val percent = if (update.size > 0) (out.filePointer * 100 / update.size).toInt() else 0
                            if (percent != shown) { shown = percent; progress(percent) }
                        }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        // A connection that ends early must not count as a finished download; the part is kept and resumed.
        if (update.size > 0 && part.length() < update.size) throw IOException("The download was interrupted")
        fun refuse(why: String): Nothing {
            part.delete()
            throw SecurityException(why)
        }
        checksum(update)?.let { expected ->
            val digest = MessageDigest.getInstance("SHA-256")
            part.inputStream().use { input ->
                val buffer = ByteArray(65536)
                while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!Secrets.same(actual, expected)) refuse("The download does not match the published checksum")
        }
        val pm = context.packageManager
        val apk = pm.getPackageArchiveInfo(part.path, PackageManager.GET_SIGNING_CERTIFICATES)
        val mine = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        if (!Updates.mayInstall(context.packageName, apk?.packageName, signers(mine), signers(apk), BuildConfig.OFFICIAL_CERT)) {
            refuse("The download is not signed with the same official key as this app")
        }
        if (apk!!.longVersionCode < mine.longVersionCode) refuse("The download is older than this app")
        if (apk.versionName != update.version.run { "$major.$minor.$patch" }) refuse("The download is not the version the release announced")
        if (!part.renameTo(File(folder(context), "update.apk"))) throw IOException("The download could not be saved")
    }

    private fun checksum(update: Update): String? {
        val name = update.apkUrl.substringAfterLast('/')
        val c = open(update.apkUrl.substringBeforeLast('/') + "/SHA256SUMS.txt")
        return try {
            if (c.responseCode != 200) null
            else c.inputStream.bufferedReader().readLines().firstOrNull { it.trim().endsWith(name) }?.trim()?.substringBefore(' ')
        } finally {
            c.disconnect()
        }
    }

    /** Opens Android's installer, or first the page where the owner allows installs from Phone Use. */
    fun install(context: Context) {
        val apk = pending(context) ?: return
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        prefs(context).edit().putString("installing", pendingVersion(context)).apply()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    internal fun notify(context: Context, title: String, text: String) {
        context.getSystemService(NotificationManager::class.java).notify(
            3, Notification.Builder(context, App.ALERTS).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title).setContentText(text).setContentIntent(openApp(context, "updates")).setAutoCancel(true).build()
        )
    }

    fun schedule(context: Context, on: Boolean) {
        val work = WorkManager.getInstance(context)
        if (!on) { work.cancelUniqueWork("check"); return }
        work.enqueueUniquePeriodicWork(
            "check", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CheckWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(1, TimeUnit.HOURS).build()
        )
    }
}

class CheckWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val waiting = Updater.pending(applicationContext)
        if (waiting != null) {
            Updater.notify(applicationContext, "Update ready to install", "Open Phone Use when it suits you.")
            return Result.success()
        }
        val update = runCatching { Updater.check(applicationContext) }.getOrElse { return Result.retry() } ?: return Result.success()
        if (Updater.announceOnce(applicationContext, update)) {
            Updater.notify(applicationContext, "Phone Use ${update.tag} is available", "Tap to see what is new and fixed.")
        }
        return Result.success()
    }
}

class DownloadWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    private fun progress(percent: Int) = Notification.Builder(applicationContext, App.SESSION)
        .setSmallIcon(R.drawable.ic_notification).setContentTitle("Downloading update").setProgress(100, percent, percent == 0)
        .setOngoing(true).build()

    private fun foreground(percent: Int) = ForegroundInfo(
        6, progress(percent), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
    )

    override fun doWork(): Result {
        // Android may refuse a foreground start from the background; the download then runs as ordinary work.
        runCatching { setForegroundAsync(foreground(0)).get() }
        return try {
            Updater.fetch(applicationContext) { percent ->
                setProgressAsync(workDataOf("percent" to percent))
                if (percent % 5 == 0) applicationContext.getSystemService(NotificationManager::class.java).notify(6, progress(percent))
            }
            Updater.notify(applicationContext, "Update ready to install", "Verified and saved. Install it when it suits you.")
            Result.success()
        } catch (e: SecurityException) {
            Updater.notify(applicationContext, "Update refused", e.message ?: "It failed verification")
            Result.failure(workDataOf("error" to e.message, "refused" to true))
        } catch (e: IOException) {
            if (runAttemptCount < 3) Result.retry() else Result.failure(workDataOf("error" to e.message))
        }
    }
}
