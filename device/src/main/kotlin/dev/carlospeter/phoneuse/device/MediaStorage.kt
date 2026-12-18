package dev.carlospeter.phoneuse.device

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dev.carlospeter.phoneuse.core.DeviceException
import dev.carlospeter.phoneuse.core.FileEntry
import dev.carlospeter.phoneuse.core.Storage
import dev.carlospeter.phoneuse.core.pathParts
import java.io.InputStream
import java.io.OutputStream

/**
 * Photos, videos and audio through MediaStore, read-only. Android asks the user for each of the three
 * permissions separately; a kind that was not granted does not appear.
 */
class MediaStorage(private val context: Context) : Storage {
    private class Kind(val root: String, val uri: Uri, val permission: String)
    private class Item(val full: String, val id: Long, val size: Long, val modified: Long)

    private val new = Build.VERSION.SDK_INT >= 33
    private val kinds = listOf(
        Kind("Photos", MediaStore.Images.Media.EXTERNAL_CONTENT_URI, if (new) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE),
        Kind("Videos", MediaStore.Video.Media.EXTERNAL_CONTENT_URI, if (new) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE),
        Kind("Audio", MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, if (new) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
    )

    /** The permissions to ask for, for the system's dialog. */
    fun permissions(): Array<String> = kinds.map { it.permission }.distinct().toTypedArray()

    private fun allowed(kind: Kind) = context.checkSelfPermission(kind.permission) == PackageManager.PERMISSION_GRANTED

    private var cache = emptyMap<String, Pair<Long, List<Item>>>()

    private fun items(kind: Kind): List<Item> {
        val now = System.currentTimeMillis()
        cache[kind.root]?.takeIf { now - it.first < 20_000 }?.let { return it.second }
        val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.RELATIVE_PATH)
        val out = ArrayList<Item>()
        val seen = HashSet<String>()
        context.contentResolver.query(kind.uri, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val folder = (c.getString(4) ?: "").trim('/')
                val full = listOf(kind.root, folder, c.getString(1) ?: continue).filter { it.isNotEmpty() }.joinToString("/")
                // Two files of one name in one folder cannot both be addressed; the first wins.
                if (seen.add(full)) out += Item(full, c.getLong(0), c.getLong(2), c.getLong(3) * 1000)
            }
        } ?: throw DeviceException("Could not read the media library.")
        cache = cache + (kind.root to (now to out))
        return out
    }

    private fun kindOf(path: String): Kind {
        val root = pathParts(path).firstOrNull() ?: throw DeviceException("Give a path.")
        return kinds.firstOrNull { it.root == root && allowed(it) } ?: throw DeviceException("\"$root\" is not available. Its permission was not granted.")
    }

    override fun roots() = kinds.filter { allowed(it) }.map { it.root }
    override fun access(root: String) = "Media library (MediaStore), read-only"
    override fun writable(root: String) = false

    override fun stat(path: String): FileEntry? {
        val clean = pathParts(path).joinToString("/")
        val all = items(kindOf(path))
        if (clean == pathParts(path)[0]) return FileEntry(clean, true, 0, 0)
        all.firstOrNull { it.full == clean }?.let { return FileEntry(clean, false, it.size, it.modified) }
        return if (all.any { it.full.startsWith("$clean/") }) FileEntry(clean, true, 0, 0) else null
    }

    override fun list(path: String): List<FileEntry> {
        val clean = pathParts(path).joinToString("/")
        val prefix = "$clean/"
        val folders = LinkedHashSet<String>()
        val files = ArrayList<FileEntry>()
        for (item in items(kindOf(path))) {
            if (!item.full.startsWith(prefix)) continue
            val rest = item.full.removePrefix(prefix)
            if ('/' in rest) folders += rest.substringBefore('/') else files += FileEntry(item.full, false, item.size, item.modified)
        }
        return folders.map { FileEntry("$prefix$it", true, 0, 0) } + files
    }

    override fun open(path: String): InputStream {
        val clean = pathParts(path).joinToString("/")
        val kind = kindOf(path)
        val item = items(kind).firstOrNull { it.full == clean } ?: throw DeviceException("There is no file at $path.")
        return context.contentResolver.openInputStream(ContentUris.withAppendedId(kind.uri, item.id)) ?: throw DeviceException("Could not open the file.")
    }

    override fun create(path: String): OutputStream = throw DeviceException("The media library is read-only.")
    override fun mkdir(path: String) = throw DeviceException("The media library is read-only.")
    override fun delete(path: String) = throw DeviceException("The media library is read-only.")
    override fun rename(path: String, name: String) = throw DeviceException("The media library is read-only.")
}
