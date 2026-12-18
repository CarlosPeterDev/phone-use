package dev.carlospeter.phoneuse.core

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** [path] looks like "Download/reports/a.pdf": the first part names a place the user opened up. */
data class FileEntry(val path: String, val folder: Boolean, val size: Long, val modified: Long) {
    val name get() = path.substringAfterLast('/')
}

data class Space(val free: Long, val total: Long)

/** The few primitive things an access method has to offer. Everything cleverer is built on these, in [FileManager]. */
interface Storage {
    fun roots(): List<String>
    /** How the root is reached, in words fit to show. */
    fun access(root: String): String
    fun writable(root: String): Boolean
    fun stat(path: String): FileEntry?
    fun list(path: String): List<FileEntry>
    fun open(path: String): InputStream
    /** A new file. Never replaces one that exists. */
    fun create(path: String): OutputStream
    fun mkdir(path: String)
    /** One file or one empty folder. */
    fun delete(path: String)
    fun rename(path: String, name: String)
    /** A move without rewriting the data, or false when this access method cannot. */
    fun relocate(from: String, to: String): Boolean = false
    fun space(root: String): Space? = null
}

fun pathParts(path: String): List<String> {
    val parts = path.split('/').filter { it.isNotEmpty() }
    if (parts.any { it == "." || it == ".." }) throw DeviceException("Paths cannot contain . or ..")
    return parts
}

fun cleanPath(path: String) = pathParts(path).joinToString("/")

/** Plain folders on a file system, for All files access and for tests. */
class LocalStorage(private val folders: () -> Map<String, File>, private val accessName: String = "All files access") : Storage {
    override fun roots() = folders().keys.toList()
    override fun access(root: String) = accessName
    override fun writable(root: String) = true

    private fun file(path: String): File {
        val parts = pathParts(path)
        if (parts.isEmpty()) throw DeviceException("Give a path.")
        val root = folders()[parts[0]] ?: throw DeviceException("\"${parts[0]}\" is not available.")
        val target = parts.drop(1).fold(root) { at, part -> File(at, part) }
        // A link inside the folder must not lead out of it.
        val base = root.canonicalPath
        val real = target.canonicalPath
        if (real != base && !real.startsWith(base + File.separator)) throw DeviceException("That path leads outside the folder.")
        return target
    }

    private fun entry(path: String, f: File) = FileEntry(path, f.isDirectory, if (f.isDirectory) 0 else f.length(), f.lastModified())

    override fun stat(path: String) = file(path).takeIf { it.exists() }?.let { entry(cleanPath(path), it) }

    override fun list(path: String): List<FileEntry> {
        val children = file(path).listFiles() ?: throw DeviceException("Could not read the folder $path. Android may not allow it.")
        return children.map { entry("${cleanPath(path)}/${it.name}", it) }
    }

    override fun open(path: String): InputStream = file(path).inputStream()

    override fun create(path: String): OutputStream {
        val f = file(path)
        if (!f.createNewFile()) throw DeviceException("$path already exists.")
        return f.outputStream()
    }

    override fun mkdir(path: String) {
        if (!file(path).mkdir()) throw DeviceException("Could not create the folder $path.")
    }

    override fun delete(path: String) {
        if (pathParts(path).size < 2) throw DeviceException("A shared folder itself cannot be deleted.")
        if (!file(path).delete()) throw DeviceException("Could not delete $path.")
    }

    override fun rename(path: String, name: String) {
        val f = file(path)
        val target = File(f.parentFile, name)
        if (target.exists()) throw DeviceException("$name already exists.")
        if (!f.renameTo(target)) throw DeviceException("Could not rename $path.")
    }

    override fun relocate(from: String, to: String): Boolean {
        val target = file(to)
        return !target.exists() && file(from).renameTo(target)
    }

    override fun space(root: String) = folders()[root]?.let { Space(it.usableSpace, it.totalSpace) }
}

/** Several access methods side by side, told apart by the root name. */
class CompositeStorage(private val backends: () -> List<Storage>) : Storage {
    private fun of(path: String): Storage {
        val root = pathParts(path).firstOrNull() ?: throw DeviceException("Give a path.")
        return backends().firstOrNull { root in it.roots() }
            ?: throw DeviceException("\"$root\" is not available. Available: ${roots().joinToString().ifEmpty { "none" }}.")
    }

    override fun roots() = backends().flatMap { it.roots() }.distinct()
    override fun access(root: String) = of(root).access(root)
    override fun writable(root: String) = of(root).writable(root)
    override fun stat(path: String) = of(path).stat(path)
    override fun list(path: String) = of(path).list(path)
    override fun open(path: String) = of(path).open(path)
    private fun changing(path: String): Storage {
        val s = of(path)
        val root = pathParts(path)[0]
        if (!s.writable(root)) throw DeviceException("$root is read-only through ${s.access(root)}.")
        return s
    }
    override fun create(path: String) = changing(path).create(path)
    override fun mkdir(path: String) = changing(path).mkdir(path)
    override fun delete(path: String) = changing(path).delete(path)
    override fun rename(path: String, name: String) = changing(path).rename(path, name)
    override fun relocate(from: String, to: String): Boolean {
        val source = changing(from)
        return changing(to) === source && source.relocate(from, to)
    }
    override fun space(root: String) = of(root).space(root)
}

enum class Category(val folder: String, private val extensions: String) {
    DOCUMENTS("Documents", "pdf doc docx xls xlsx ppt pptx odt ods odp txt md rtf csv epub"),
    IMAGES("Images", "jpg jpeg png gif webp heic heif bmp svg raw dng"),
    VIDEOS("Videos", "mp4 mkv mov avi webm 3gp flv m4v ts"),
    AUDIO("Audio", "mp3 m4a aac wav ogg opus flac amr mid"),
    ARCHIVES("Archives", "zip rar 7z tar gz bz2 xz"),
    CODE("Code", "kt java py js jsx tsx c h cpp cs go rs rb php html css json xml yml yaml sh dart swift sql gradle"),
    APPS("APKs", "apk apks xapk aab"),
    OTHER("Other", "");

    companion object {
        private val byExtension = entries.flatMap { c -> c.extensions.split(' ').filter { it.isNotEmpty() }.map { it to c } }.toMap()
        fun of(name: String) = byExtension[name.substringAfterLast('.', "").lowercase()] ?: OTHER
    }
}

data class Query(
    val text: String = "", val category: Category? = null, val minBytes: Long = 0,
    val newerThanDays: Int = 0, val olderThanDays: Int = 0
)

enum class OpStatus { PENDING, DONE, FAILED, UNDONE }

/** One change, written down before it is made, so an interrupted one can be found afterwards. */
data class Operation(
    val id: String, val time: Long, val kind: String, val from: String, val to: String,
    val bytes: Long, val status: OpStatus, val note: String = ""
)

class OperationLog(private val file: File?, private val clock: () -> Long = System::currentTimeMillis) {
    private val entries = ArrayList<Operation>()
    private var counter = 0

    init {
        val saved = file?.takeIf { it.exists() }?.let { runCatching { Json.obj(it.readText()) }.getOrNull() }
        saved?.get("operations").asList().forEach { raw ->
            val m = raw.asMap()
            val status = OpStatus.entries.firstOrNull { it.name == m.str("status") } ?: return@forEach
            entries += Operation(
                m.str("id"), (m["time"] as? Number)?.toLong() ?: 0, m.str("kind"), m.str("from"), m.str("to"),
                (m["bytes"] as? Number)?.toLong() ?: 0, status, m.str("note")
            )
        }
    }

    @Synchronized fun all(): List<Operation> = entries.toList()

    @Synchronized
    fun begin(kind: String, from: String, to: String, bytes: Long): Operation {
        val op = Operation("${clock().toString(36)}-${counter++}", clock(), kind, from, to, bytes, OpStatus.PENDING)
        entries += op
        // The trash is found through this log, so entries for files still in it are kept.
        while (entries.size > 1000) {
            val i = entries.indexOfFirst { !(it.kind == "trash" && it.status == OpStatus.DONE) }
            entries.removeAt(if (i < 0) 0 else i)
        }
        save()
        return op
    }

    @Synchronized
    fun finish(id: String, status: OpStatus, note: String = "") {
        val i = entries.indexOfFirst { it.id == id }
        if (i >= 0) entries[i] = entries[i].copy(status = status, note = note.ifEmpty { entries[i].note })
        save()
    }

    @Synchronized fun clear() { entries.removeAll { !(it.kind == "trash" && it.status == OpStatus.DONE) }; save() }

    private fun save() {
        val target = file ?: return
        val text = Json.write(mapOf("operations" to entries.map {
            mapOf("id" to it.id, "time" to it.time, "kind" to it.kind, "from" to it.from, "to" to it.to,
                "bytes" to it.bytes, "status" to it.status.name, "note" to it.note)
        }))
        target.parentFile?.mkdirs()
        val temp = File(target.path + ".tmp")
        temp.writeText(text)
        temp.renameTo(target)
    }
}

fun sizeText(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / (1L shl 20).toDouble())
    bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

/** A batch worked out in advance, so it can be shown before anything happens. */
class Batch(val title: String, val items: List<Pair<FileEntry, String>>, val kind: String) {
    val bytes get() = items.sumOf { it.first.size }
    fun preview(): String {
        val lines = items.take(100).joinToString("\n") { (f, to) -> if (kind == "trash") f.path else "${f.path} → $to" }
        val more = if (items.size > 100) "\n… and ${items.size - 100} more" else ""
        return "${items.size} files, ${sizeText(bytes)}\n$lines$more"
    }
}

/**
 * All file work, for the agent and the Files screen alike. Nothing here overwrites a file, copies are
 * checked by SHA-256, and deleting moves to a trash folder unless the trash itself is emptied.
 * Long walks stop when the calling thread is interrupted.
 */
class FileManager(
    private val storage: Storage,
    val log: OperationLog = OperationLog(null),
    private val clock: () -> Long = System::currentTimeMillis
) {
    private companion object {
        const val TRASH = ".phoneuse-trash"
        const val PART = ".phoneuse-part"
        const val MAX_FILES = 20_000
        const val MAX_EXTRACT = 2L shl 30
    }

    fun roots() = storage.roots()
    fun access(root: String) = storage.access(root)
    fun writable(root: String) = storage.writable(root)
    fun space(root: String) = storage.space(root)

    private fun stopIfAsked() {
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Stopped.")
    }

    fun entry(path: String) = storage.stat(path) ?: throw DeviceException("There is no file or folder at $path.")
    private fun file(path: String) = entry(path).also { if (it.folder) throw DeviceException("$path is a folder.") }

    fun list(path: String): List<FileEntry> {
        if (!entry(path).folder) throw DeviceException("$path is not a folder.")
        return storage.list(path).filter { it.name != TRASH }.sortedWith(compareBy({ !it.folder }, { it.name.lowercase() }))
    }

    /** Every file below a folder. [truncated] is set when the limit cut the walk short. */
    data class Walk(val files: List<FileEntry>, val truncated: Boolean, val unreadable: Int)

    fun walk(path: String, progress: (Int) -> Unit = {}): Walk {
        val queue = ArrayDeque<String>()
        if (path.isBlank()) queue.addAll(storage.roots()) else if (entry(path).folder) queue.add(cleanPath(path)) else return Walk(listOf(entry(path)), false, 0)
        val out = ArrayList<FileEntry>()
        var unreadable = 0
        while (queue.isNotEmpty()) {
            stopIfAsked()
            val children = try { storage.list(queue.removeFirst()) } catch (e: DeviceException) { unreadable++; continue }
            for (child in children) {
                if (child.folder) { if (child.name != TRASH) queue.add(child.path) } else out.add(child)
                if (out.size >= MAX_FILES) return Walk(out, true, unreadable)
            }
            progress(out.size)
        }
        return Walk(out, false, unreadable)
    }

    private fun warnings(w: Walk) = buildString {
        if (w.truncated) append("\n(Stopped at $MAX_FILES files; search a smaller folder for the rest.)")
        if (w.unreadable > 0) append("\n(${w.unreadable} folders could not be read.)")
    }

    fun search(path: String, q: Query): Pair<List<FileEntry>, String> {
        val w = walk(path)
        val now = clock()
        val day = 86_400_000L
        val words = q.text.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val found = w.files.filter { f ->
            val where = f.path.lowercase()
            words.all { it in where } &&
                (q.category == null || Category.of(f.name) == q.category) &&
                f.size >= q.minBytes &&
                (q.newerThanDays <= 0 || f.modified >= now - q.newerThanDays * day) &&
                (q.olderThanDays <= 0 || f.modified < now - q.olderThanDays * day)
        }.sortedByDescending { if (q.minBytes > 0) it.size else it.modified }
        return found to warnings(w)
    }

    fun describe(files: List<FileEntry>, limit: Int = 100): String {
        if (files.isEmpty()) return "Nothing found."
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val more = if (files.size > limit) "\n… ${files.size - limit} more" else ""
        return "${files.size} files, ${sizeText(files.sumOf { it.size })}\n" +
            files.take(limit).joinToString("\n") { "${it.path} (${sizeText(it.size)}, ${date.format(Date(it.modified))})" } + more
    }

    fun hash(path: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        storage.open(path).use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                stopIfAsked()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Groups of files with identical contents. Only files of equal size are read. */
    fun duplicates(path: String, progress: (Int) -> Unit = {}): Pair<List<List<FileEntry>>, String> {
        val w = walk(path, progress)
        val groups = w.files.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }.flatMap { same ->
            same.groupBy { f -> try { hash(f.path) } catch (e: InterruptedException) { throw e } catch (e: Exception) { "unreadable:${f.path}" } }
                .values.filter { it.size > 1 }
        }.sortedByDescending { it[0].size * (it.size - 1) }
        return groups to warnings(w)
    }

    fun info(path: String): String {
        val e = entry(path)
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(e.modified))
        return if (e.folder) "${e.path}: folder, ${storage.list(path).size} items, changed $date"
        else "${e.path}: ${Category.of(e.name).folder}, ${e.size} bytes, changed $date, sha256 ${hash(path)}"
    }

    fun compare(a: String, b: String): String {
        val x = file(a); val y = file(b)
        return if (x.size == y.size && hash(a) == hash(b)) "Identical contents (${sizeText(x.size)})."
        else "Different: ${x.path} is ${x.size} bytes, ${y.path} is ${y.size} bytes."
    }

    fun readText(path: String, limit: Int = 20_000): String {
        file(path)
        val bytes = storage.open(path).use { input ->
            val buffer = ByteArray(limit + 1)
            var n = 0
            while (n < buffer.size) {
                val r = input.read(buffer, n, buffer.size - n)
                if (r < 0) break
                n += r
            }
            buffer.copyOf(n)
        }
        if (bytes.take(4000).any { it == 0.toByte() }) throw DeviceException("That is not a text file.")
        return String(bytes, 0, minOf(bytes.size, limit)) + if (bytes.size > limit) "\n… (cut off)" else ""
    }

    fun report(path: String): String {
        val w = walk(path)
        val byType = w.files.groupBy { Category.of(it.name) }.entries.sortedByDescending { e -> e.value.sumOf { it.size } }
        val base = cleanPath(path)
        val byFolder = w.files.groupBy { f ->
            val rest = f.path.removePrefix(base).trim('/')
            if (rest.contains('/')) rest.substringBefore('/') + "/" else "(files here)"
        }.entries.sortedByDescending { e -> e.value.sumOf { it.size } }
        val space = if (path.isBlank()) null else storage.space(pathParts(path)[0])
        return buildString {
            space?.let { append("Storage: ${sizeText(it.total - it.free)} used, ${sizeText(it.free)} free of ${sizeText(it.total)}\n") }
            append("${w.files.size} files, ${sizeText(w.files.sumOf { it.size })}\n\nBy type:\n")
            byType.forEach { e -> append("${e.key.folder}: ${e.value.size} files, ${sizeText(e.value.sumOf { it.size })}\n") }
            append("\nBy folder:\n")
            byFolder.take(15).forEach { e -> append("${e.key} ${sizeText(e.value.sumOf { it.size })}\n") }
            append("\nLargest:\n")
            w.files.sortedByDescending { it.size }.take(15).forEach { append("${it.path} (${sizeText(it.size)})\n") }
            append(warnings(w))
        }.trim()
    }

    private fun checkName(name: String) {
        if (name.isBlank() || '/' in name || '\u0000' in name || name == "." || name == ".." || name == TRASH) throw DeviceException("That is not a valid name.")
    }

    private fun parentOf(path: String): String {
        val parts = pathParts(path)
        if (parts.size < 2) throw DeviceException("Give a path inside a folder.")
        checkName(parts.last())
        return parts.dropLast(1).joinToString("/")
    }

    private fun requireFree(path: String) {
        if (storage.stat(path) != null) throw DeviceException("$path already exists; nothing is ever overwritten.")
    }

    private fun <T> logged(kind: String, from: String, to: String, bytes: Long, work: () -> T): T {
        val op = log.begin(kind, from, to, bytes)
        return try {
            work().also { log.finish(op.id, OpStatus.DONE) }
        } catch (e: Exception) {
            log.finish(op.id, OpStatus.FAILED, e.message ?: e.javaClass.simpleName)
            throw e
        }
    }

    fun createFolder(path: String) {
        parentOf(path)
        requireFree(path)
        logged("folder", "", cleanPath(path), 0) { storage.mkdir(path) }
    }

    private fun ensureFolder(path: String) {
        val existing = storage.stat(path)
        if (existing != null) {
            if (!existing.folder) throw DeviceException("$path is a file, not a folder.")
            return
        }
        // Not parentOf: the trash folder has a name that people may not choose.
        val parts = pathParts(path)
        if (parts.size < 2) throw DeviceException("Give a path inside a folder.")
        ensureFolder(parts.dropLast(1).joinToString("/"))
        storage.mkdir(path)
    }

    /** Writes under a temporary name, checks the checksum, then gives it the real name. */
    private fun verifiedCopy(from: FileEntry, to: String) {
        val folder = parentOf(to)
        requireFree(to)
        storage.space(pathParts(to)[0])?.let {
            if (it.free < from.size + (8L shl 20)) throw DeviceException("Not enough free space: ${sizeText(from.size)} needed, ${sizeText(it.free)} free.")
        }
        val part = "$folder/${to.substringAfterLast('/')}$PART"
        if (storage.stat(part) != null) storage.delete(part)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            storage.open(from.path).use { input ->
                storage.create(part).use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        stopIfAsked()
                        val n = input.read(buffer)
                        if (n < 0) break
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                    }
                }
            }
            val expected = digest.digest().joinToString("") { "%02x".format(it) }
            if (hash(part) != expected) throw DeviceException("The copy does not match the original.")
            storage.rename(part, to.substringAfterLast('/'))
        } catch (e: Exception) {
            val interrupted = Thread.interrupted()
            runCatching { if (storage.stat(part) != null) storage.delete(part) }
            if (interrupted) Thread.currentThread().interrupt()
            throw e
        }
    }

    fun copy(from: String, to: String) {
        val source = entry(from)
        if (source.folder) throw DeviceException("To back up a whole folder, compress it instead.")
        logged("copy", source.path, cleanPath(to), source.size) { verifiedCopy(source, cleanPath(to)) }
    }

    private fun moveFile(source: FileEntry, to: String) {
        requireFree(to)
        val done = storage.relocate(source.path, to)
        if (!done) {
            verifiedCopy(source, to)
            // Removed only after the copy has been checked.
            storage.delete(source.path)
        }
        val moved = storage.stat(to)
        if (moved == null || moved.size != source.size || storage.stat(source.path) != null) throw DeviceException("The move could not be verified.")
    }

    fun move(from: String, to: String) {
        val source = entry(from)
        if (source.folder) throw DeviceException("Moving whole folders is not supported; move the files in them.")
        parentOf(from)
        logged("move", source.path, cleanPath(to), source.size) { moveFile(source, cleanPath(to)) }
    }

    fun rename(path: String, name: String) {
        checkName(name)
        val source = entry(path)
        val target = "${parentOf(path)}/$name"
        requireFree(target)
        logged("rename", source.path, target, source.size) {
            storage.rename(path, name)
            if (storage.stat(target) == null) throw DeviceException("The rename could not be verified.")
        }
    }

    /** Moves a file into the trash of its own root, from where it can be restored. Empty folders are just removed. */
    fun trash(path: String) {
        val source = entry(path)
        parentOf(path)
        if (source.folder) {
            if (storage.list(path).isNotEmpty()) throw DeviceException("Only empty folders can be deleted.")
            logged("delete", source.path, "", 0) { storage.delete(path) }
            return
        }
        val bin = "${pathParts(path)[0]}/$TRASH"
        ensureFolder(bin)
        val target = "$bin/${clock().toString(36)}-${log.all().size}-${source.name}"
        logged("trash", source.path, target, source.size) { moveFile(source, target) }
    }

    fun trashed(): List<Operation> = log.all().filter { it.kind == "trash" && it.status == OpStatus.DONE && it.from.isNotEmpty() }

    fun restore(id: String): String {
        val op = trashed().firstOrNull { it.id == id } ?: throw DeviceException("That is not in the trash.")
        val source = entry(op.to)
        ensureFolder(parentOf(op.from))
        var target = op.from
        if (storage.stat(target) != null) target = freeName(op.from, "restored")
        logged("restore", op.to, target, source.size) { moveFile(source, target) }
        log.finish(op.id, OpStatus.UNDONE)
        return target
    }

    /** Deletes for good what PhoneUse put in the trash. This is the only way space is actually freed. */
    fun emptyTrash(): String {
        var count = 0
        var bytes = 0L
        var failed = 0
        for (op in trashed()) {
            stopIfAsked()
            try {
                if (storage.stat(op.to) != null) { storage.delete(op.to); bytes += op.bytes; count++ }
                log.finish(op.id, OpStatus.FAILED, "Deleted permanently")
            } catch (e: DeviceException) {
                failed++
            }
        }
        return "Permanently deleted $count files, freeing ${sizeText(bytes)}." + if (failed > 0) " $failed could not be deleted." else ""
    }

    private fun freeName(path: String, tag: String = "", taken: Set<String> = emptySet()): String {
        if (path !in taken && storage.stat(path) == null) return path
        val folder = path.substringBeforeLast('/')
        val name = path.substringAfterLast('/')
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        var n = 2
        while (true) {
            val suffix = if (tag.isEmpty()) "$n" else if (n == 2) tag else "$tag $n"
            val candidate = "$folder/${name.substring(0, dot)} ($suffix)${name.substring(dot)}"
            if (candidate !in taken && storage.stat(candidate) == null) return candidate
            n++
        }
    }

    private fun lines(paths: String) = paths.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        .also { if (it.isEmpty()) throw DeviceException("Give at least one path.") }
        .also { if (it.size > 500) throw DeviceException("At most 500 files at a time.") }

    fun planTrash(paths: String) = Batch("Move to trash", lines(paths).map { file(it).also { f -> parentOf(f.path) } to "" }, "trash")

    fun planMove(paths: String, folder: String): Batch {
        val taken = mutableSetOf<String>()
        val items = lines(paths).map { p ->
            val f = file(p)
            parentOf(f.path)
            val to = freeName("${cleanPath(folder)}/${f.name}", taken = taken)
            taken += to
            f to to
        }
        return Batch("Move into ${cleanPath(folder)}", items, "move")
    }

    fun planOrganize(path: String, byDate: Boolean): Batch {
        val month = SimpleDateFormat("yyyy-MM", Locale.US)
        val taken = mutableSetOf<String>()
        val items = list(path).filter { !it.folder }.map { f ->
            val sub = if (byDate) month.format(Date(f.modified)) else Category.of(f.name).folder
            val to = freeName("${cleanPath(path)}/$sub/${f.name}", taken = taken)
            taken += to
            f to to
        }
        if (items.isEmpty()) throw DeviceException("There are no loose files in $path.")
        return Batch("Organize ${cleanPath(path)} by " + if (byDate) "month" else "type", items, "move")
    }

    fun planRename(path: String, prefix: String): Batch {
        checkName(prefix)
        val files = list(path).filter { !it.folder }.sortedWith(compareBy({ it.modified }, { it.name }))
        if (files.isEmpty()) throw DeviceException("There are no files in $path.")
        val width = maxOf(3, files.size.toString().length)
        val items = files.mapIndexed { i, f ->
            val ext = f.name.substringAfterLast('.', "").let { if (it.isEmpty() || it.length == f.name.length - 1) "" else ".$it" }
            f to "${cleanPath(path)}/$prefix-${(i + 1).toString().padStart(width, '0')}$ext"
        }
        items.firstOrNull { (f, to) -> f.path != to && storage.stat(to) != null }?.let { throw DeviceException("${it.second} already exists; choose another prefix.") }
        return Batch("Rename files in ${cleanPath(path)}", items.filter { it.first.path != it.second }, "move")
    }

    /** Carries out a previewed batch. A file that changed since the preview is left alone. */
    fun apply(batch: Batch): String {
        var done = 0
        var bytes = 0L
        val failures = mutableListOf<String>()
        var stopped = false
        for ((planned, to) in batch.items) {
            if (Thread.currentThread().isInterrupted) { stopped = true; break }
            try {
                val now = file(planned.path)
                if (now.size != planned.size || now.modified != planned.modified) throw DeviceException("changed since the preview")
                if (batch.kind == "trash") trash(now.path) else {
                    ensureFolder(parentOf(to))
                    logged("move", now.path, to, now.size) { moveFile(now, to) }
                }
                done++
                bytes += planned.size
            } catch (e: InterruptedException) {
                stopped = true
                break
            } catch (e: Exception) {
                failures += "${planned.path}: ${e.message}"
            }
        }
        val verb = if (batch.kind == "trash") "Moved to trash" else "Moved or renamed"
        return buildString {
            append("$verb and verified $done of ${batch.items.size} files (${sizeText(bytes)}).")
            if (batch.kind == "trash") append(" They can be restored; space is freed only when the trash is emptied.")
            if (stopped) append(" Stopped before the rest.")
            if (failures.isNotEmpty()) append("\nNot done:\n" + failures.take(20).joinToString("\n"))
        }
    }

    fun compress(path: String, zip: String) {
        val to = cleanPath(zip)
        if (!to.endsWith(".zip", true)) throw DeviceException("The archive name must end in .zip.")
        val source = entry(path)
        val base = parentOf(path)
        val folder = parentOf(to)
        requireFree(to)
        if (to.startsWith(source.path + "/")) throw DeviceException("Put the archive outside the folder being compressed.")
        val walk = walk(path)
        if (walk.truncated || walk.unreadable > 0) throw DeviceException("Not every file could be listed, so no archive was made.")
        val part = "$folder/${to.substringAfterLast('/')}$PART"
        if (storage.stat(part) != null) storage.delete(part)
        logged("compress", source.path, to, walk.files.sumOf { it.size }) {
            try {
                ZipOutputStream(storage.create(part)).use { out ->
                    for (f in walk.files) {
                        stopIfAsked()
                        out.putNextEntry(ZipEntry(f.path.removePrefix("$base/")))
                        storage.open(f.path).use { it.copyTo(out) }
                        out.closeEntry()
                    }
                }
                // Read back, so a damaged archive is not reported as a backup.
                var entries = 0
                ZipInputStream(storage.open(part)).use { input ->
                    val buffer = ByteArray(65536)
                    while (input.nextEntry != null) { while (input.read(buffer) >= 0) stopIfAsked(); entries++ }
                }
                if (entries != walk.files.size) throw DeviceException("The archive is incomplete.")
                storage.rename(part, to.substringAfterLast('/'))
            } catch (e: Exception) {
                val interrupted = Thread.interrupted()
                runCatching { if (storage.stat(part) != null) storage.delete(part) }
                if (interrupted) Thread.currentThread().interrupt()
                throw e
            }
        }
    }

    /** Extracts into a new folder. Entries that try to leave it are refused. */
    fun extract(zip: String, folder: String): String {
        val source = file(zip)
        val to = cleanPath(folder)
        parentOf(to)
        requireFree(to)
        val free = storage.space(pathParts(to)[0])?.free ?: Long.MAX_VALUE
        val limit = minOf(MAX_EXTRACT, free - (8L shl 20))
        var count = 0
        var bytes = 0L
        logged("extract", source.path, to, source.size) {
            storage.mkdir(to)
            ZipInputStream(storage.open(source.path)).use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    val entry = input.nextEntry ?: break
                    stopIfAsked()
                    val parts = entry.name.split('/', '\\').filter { it.isNotEmpty() }
                    if (parts.any { it == ".." || it == "." || it == TRASH }) throw DeviceException("The archive contains an unsafe path and was not extracted further.")
                    if (parts.isEmpty()) continue
                    val target = "$to/${parts.joinToString("/")}"
                    if (entry.isDirectory) { ensureFolder(target); continue }
                    if (++count > 5000) throw DeviceException("The archive has too many files.")
                    ensureFolder(target.substringBeforeLast('/'))
                    storage.create(freeName(target)).use { out ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            bytes += n
                            if (bytes > limit) throw DeviceException("The archive is too large to extract here.")
                            out.write(buffer, 0, n)
                        }
                    }
                }
            }
            if (count == 0) throw DeviceException("That is not a zip archive with files in it.")
        }
        return "Extracted $count files (${sizeText(bytes)}) to $to."
    }

    /**
     * Called at start-up: changes that were cut off are marked and their half-written files removed.
     * The originals are still there, because they are only removed after a copy was verified.
     */
    fun recover(): List<Operation> = log.all().filter { it.status == OpStatus.PENDING }.onEach { op ->
        if (op.to.isNotEmpty()) runCatching {
            val part = op.to + PART
            if (storage.stat(part) != null) storage.delete(part)
        }
        log.finish(op.id, OpStatus.FAILED, "Interrupted")
    }
}

/**
 * The only things PhoneUse can ask of a shell over Android debugging. Each builds one fixed command from
 * checked arguments; there is no way to pass a command through.
 */
object AdbCommands {
    enum class Read { LIST, FOLDER_SIZES, STAT, FREE_SPACE, PACKAGES, PACKAGE_INFO }
    enum class Change { MAKE_FOLDER, COPY, MOVE, DELETE }

    private val packageName = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    private const val SHARED = "/sdcard"

    fun path(value: String, allowTop: Boolean = false): String {
        val p = value.replace(Regex("^/storage/emulated/0(?=/|$)"), SHARED).trimEnd('/')
        require(p == SHARED && allowTop || p.startsWith("$SHARED/")) { "Only shared storage (/sdcard/…) is allowed." }
        require(p.length <= 1000 && p.none { it.isISOControl() }) { "That path has characters that are not allowed." }
        require(p.split('/').none { it == "." || it == ".." } && "//" !in p) { "Paths cannot contain . or .." }
        return p
    }

    /** The app whose folder under Android/data, obb or media this is, or null. */
    fun appOf(path: String): String? =
        Regex("^$SHARED/Android/(?:data|obb|media)/([^/]+)", RegexOption.IGNORE_CASE).find(path(path, true))?.groupValues?.get(1)

    private fun quote(value: String) = "'" + value.replace("'", "'\\''") + "'"

    fun read(what: Read, target: String): String = when (what) {
        Read.LIST -> "ls -lA ${quote(path(target, true))}"
        Read.FOLDER_SIZES -> "du -k -d 1 ${quote(path(target, true))}"
        Read.STAT -> "stat -c '%n|%s bytes|%y' ${quote(path(target, true))}"
        Read.FREE_SPACE -> "df -h /data $SHARED"
        Read.PACKAGES -> "pm list packages -3"
        Read.PACKAGE_INFO -> {
            require(packageName.matches(target)) { "That is not a package name." }
            "dumpsys package ${quote(target)} | grep -E 'versionName|versionCode|firstInstallTime|lastUpdateTime|dataDir|DEBUGGABLE|targetSdk'"
        }
    }

    fun change(action: Change, from: String, to: String): String {
        val source = path(from)
        // The standard folders at the top of storage are never changed as a whole.
        require(action == Change.MAKE_FOLDER || source.removePrefix("$SHARED/").let { '/' in it && !Regex("(?i)Android(/(data|obb|media)(/[^/]+)?)?").matches(it) }) {
            "A top-level or app folder cannot be changed as a whole."
        }
        return when (action) {
            Change.MAKE_FOLDER -> "mkdir ${quote(source)}"
            // No -f and no -r: nothing is overwritten and no folder tree is removed.
            Change.COPY -> path(to).let { "[ ! -e ${quote(it)} ] && cp ${quote(source)} ${quote(it)} && cmp ${quote(source)} ${quote(it)}" }
            Change.MOVE -> path(to).let { "[ ! -e ${quote(it)} ] && mv -n ${quote(source)} ${quote(it)} && [ -e ${quote(it)} ] && [ ! -e ${quote(source)} ]" }
            Change.DELETE -> "[ -f ${quote(source)} ] && rm ${quote(source)} && [ ! -e ${quote(source)} ]"
        }
    }
}

/** What only the device itself can tell: app storage figures and the debugging shell. */
interface SystemStorage {
    /** Per-app storage use, or an explanation of the access it needs. */
    fun appStorage(): String
    /** Why ADB cannot be used now, or null when it can. */
    fun adbUnavailable(): String?
    /** Runs one command built by [AdbCommands]; throws [DeviceException] when it fails. */
    fun adb(command: String): String
}
