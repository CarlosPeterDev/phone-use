package dev.carlospeter.phoneuse.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import dev.carlospeter.phoneuse.core.DeviceException
import dev.carlospeter.phoneuse.core.FileBackend
import java.security.MessageDigest

/**
 * Files inside folders the user picked with Android's own folder chooser, and nowhere else. No storage
 * permission is needed, and a folder stops being reachable as soon as the user removes it.
 */
class SharedFiles(private val context: Context) : FileBackend {
    private class Entry(val tree: Uri, val id: String, val name: String, val folder: Boolean, val size: Long) {
        val uri: Uri get() = DocumentsContract.buildDocumentUriUsingTree(tree, id)
    }

    private val resolver get() = context.contentResolver

    /** Shared folders by the name the model uses for them. */
    fun roots(): Map<String, Uri> {
        val out = LinkedHashMap<String, Uri>()
        for (p in resolver.persistedUriPermissions.filter { it.isReadPermission }.sortedBy { it.persistedTime }) {
            val id = runCatching { DocumentsContract.getTreeDocumentId(p.uri) }.getOrNull() ?: continue
            val base = id.substringAfterLast(':').substringAfterLast('/').ifBlank { "Storage" }
            var name = base
            var n = 2
            while (name in out) name = "$base-${n++}"
            out[name] = p.uri
        }
        return out
    }

    fun add(tree: Uri) = resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

    fun remove(tree: Uri) = resolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

    private fun children(parent: Entry): List<Entry> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(parent.tree, parent.id)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
        return resolver.query(uri, columns, null, null, null)?.use { c ->
            buildList {
                while (c.moveToNext()) add(Entry(parent.tree, c.getString(0), c.getString(1) ?: "", c.getString(2) == Document.MIME_TYPE_DIR, c.getLong(3)))
            }
        } ?: throw DeviceException("Could not read the folder ${parent.name}.")
    }

    private fun parts(path: String): List<String> {
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.any { it == "." || it == ".." }) throw DeviceException("Paths cannot contain . or ..")
        return parts
    }

    private fun find(path: String): Entry? {
        val parts = parts(path)
        if (parts.isEmpty()) return null
        val tree = roots()[parts[0]] ?: throw DeviceException("\"${parts[0]}\" is not a shared folder. Shared: ${roots().keys.joinToString().ifEmpty { "none" }}.")
        var at = Entry(tree, DocumentsContract.getTreeDocumentId(tree), parts[0], true, 0)
        for (part in parts.drop(1)) {
            if (!at.folder) return null
            at = children(at).firstOrNull { it.name == part } ?: return null
        }
        return at
    }

    private fun need(path: String) = find(path) ?: throw DeviceException("There is no file or folder at $path.")

    private fun parentOf(path: String): Pair<Entry, String> {
        val parts = parts(path)
        if (parts.size < 2) throw DeviceException("Give a path inside a shared folder.")
        val parent = need(parts.dropLast(1).joinToString("/"))
        if (!parent.folder) throw DeviceException("${parent.name} is not a folder.")
        return parent to parts.last()
    }

    override fun list(path: String): String {
        if (parts(path).isEmpty()) {
            return roots().keys.joinToString("\n") { "$it/" }.ifEmpty { "No folders are shared yet. The user can add one under Device control." }
        }
        val entry = need(path)
        if (!entry.folder) return "${entry.name}, ${entry.size} bytes"
        val all = children(entry).sortedWith(compareBy({ !it.folder }, { it.name.lowercase() }))
        val more = if (all.size > 300) "\n… ${all.size - 300} more" else ""
        return all.take(300).joinToString("\n") { if (it.folder) "${it.name}/" else "${it.name} (${it.size} bytes)" }.ifEmpty { "(empty)" } + more
    }

    override fun read(path: String): String {
        val entry = need(path)
        if (entry.folder) throw DeviceException("That is a folder.")
        val bytes = resolver.openInputStream(entry.uri)?.use { input ->
            val buffer = ByteArray(20_001)
            var n = 0
            while (n < buffer.size) {
                val r = input.read(buffer, n, buffer.size - n)
                if (r < 0) break
                n += r
            }
            buffer.copyOf(n)
        } ?: throw DeviceException("Could not open the file.")
        if (bytes.take(4000).any { it == 0.toByte() }) throw DeviceException("That is not a text file.")
        return String(bytes, 0, minOf(bytes.size, 20_000)) + if (bytes.size > 20_000) "\n… (cut off)" else ""
    }

    /** Every file below a folder, with its path. Bounded so a huge tree cannot run for ever. */
    private fun walk(path: String): List<Pair<String, Entry>> {
        val start = need(path)
        val out = mutableListOf<Pair<String, Entry>>()
        val queue = ArrayDeque(listOf(path.trim('/') to start))
        var visited = 0
        while (queue.isNotEmpty() && visited < 5000) {
            val (at, folder) = queue.removeFirst()
            for (child in children(folder)) {
                visited++
                val full = "$at/${child.name}"
                if (child.folder) queue.add(full to child) else out.add(full to child)
            }
        }
        return out
    }

    override fun search(path: String, query: String): String =
        walk(path).filter { it.second.name.contains(query, ignoreCase = true) }.take(200)
            .joinToString("\n") { "${it.first} (${it.second.size} bytes)" }.ifEmpty { "Nothing found." }

    private fun hash(entry: Entry): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        resolver.openInputStream(entry.uri)!!.use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    override fun duplicates(path: String): String {
        // Only files of equal size can be identical, so only those are read.
        val groups = walk(path).filter { it.second.size > 0 }.groupBy { it.second.size }.values.filter { it.size > 1 }
            .flatMap { same -> same.groupBy { hash(it.second) }.filterKeys { it != null }.values.filter { it.size > 1 } }
        if (groups.isEmpty()) return "No identical files found."
        return groups.take(50).joinToString("\n\n") { group -> "${group[0].second.size} bytes each:\n" + group.joinToString("\n") { it.first } }
    }

    private fun mime(name: String) =
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

    override fun createFolder(path: String) {
        val (parent, name) = parentOf(path)
        if (find(path) != null) throw DeviceException("$path already exists.")
        DocumentsContract.createDocument(resolver, parent.uri, Document.MIME_TYPE_DIR, name) ?: throw DeviceException("Could not create the folder.")
    }

    override fun copy(from: String, to: String) {
        val source = need(from)
        if (source.folder) throw DeviceException("Copying whole folders is not supported.")
        val (parent, name) = parentOf(to)
        // Never overwrites.
        if (find(to) != null) throw DeviceException("$to already exists.")
        val target = DocumentsContract.createDocument(resolver, parent.uri, mime(name), name) ?: throw DeviceException("Could not create $to.")
        try {
            resolver.openInputStream(source.uri)!!.use { input -> resolver.openOutputStream(target)!!.use { input.copyTo(it) } }
            val copied = need(to)
            if (copied.size != source.size) throw DeviceException("The copy is incomplete.")
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, target) }
            throw e
        }
    }

    override fun move(from: String, to: String) {
        copy(from, to)
        // Removed only after the copy has been checked.
        delete(from)
    }

    override fun rename(path: String, name: String) {
        if (name.isBlank() || '/' in name || name == "." || name == "..") throw DeviceException("That is not a valid name.")
        val (parent, _) = parentOf(path)
        val entry = need(path)
        if (children(parent).any { it.name == name }) throw DeviceException("$name already exists.")
        DocumentsContract.renameDocument(resolver, entry.uri, name) ?: throw DeviceException("Could not rename.")
    }

    override fun delete(path: String) {
        parentOf(path)
        val entry = need(path)
        if (entry.folder && children(entry).isNotEmpty()) throw DeviceException("Only empty folders can be deleted.")
        if (!DocumentsContract.deleteDocument(resolver, entry.uri)) throw DeviceException("Could not delete $path.")
    }
}
