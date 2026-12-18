package dev.carlospeter.phoneuse.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import dev.carlospeter.phoneuse.core.DeviceException
import dev.carlospeter.phoneuse.core.FileEntry
import dev.carlospeter.phoneuse.core.Space
import dev.carlospeter.phoneuse.core.Storage
import dev.carlospeter.phoneuse.core.pathParts
import java.io.InputStream
import java.io.OutputStream

/**
 * Folders the user picked with Android's own folder chooser (Storage Access Framework), and nowhere else.
 * No storage permission is needed, and a folder stops being reachable when the user removes it.
 */
class SafStorage(private val context: Context) : Storage {
    private class Node(val tree: Uri, val id: String, val name: String, val folder: Boolean, val size: Long, val modified: Long) {
        val uri: Uri get() = DocumentsContract.buildDocumentUriUsingTree(tree, id)
    }

    private val resolver get() = context.contentResolver

    /** Picked folders by the name used in paths. */
    fun trees(): Map<String, Uri> {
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

    override fun roots() = trees().keys.toList()
    override fun access(root: String) = "Folder you picked (Storage Access Framework)"
    override fun writable(root: String) = true

    private fun children(parent: Node): List<Node> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(parent.tree, parent.id)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        return resolver.query(uri, columns, null, null, null)?.use { c ->
            buildList {
                while (c.moveToNext()) add(Node(parent.tree, c.getString(0), c.getString(1) ?: "", c.getString(2) == Document.MIME_TYPE_DIR, c.getLong(3), c.getLong(4)))
            }
        } ?: throw DeviceException("Could not read the folder ${parent.name}.")
    }

    private fun find(path: String): Node? {
        val parts = pathParts(path)
        val tree = trees()[parts.firstOrNull() ?: return null] ?: throw DeviceException("\"${parts[0]}\" is not a folder you opened up.")
        var at = Node(tree, DocumentsContract.getTreeDocumentId(tree), parts[0], true, 0, 0)
        for (part in parts.drop(1)) {
            if (!at.folder) return null
            at = children(at).firstOrNull { it.name == part } ?: return null
        }
        return at
    }

    private fun need(path: String) = find(path) ?: throw DeviceException("There is no file or folder at $path.")

    private fun entry(path: String, n: Node) = FileEntry(path, n.folder, if (n.folder) 0 else n.size, n.modified)

    override fun stat(path: String) = find(path)?.let { entry(pathParts(path).joinToString("/"), it) }

    override fun list(path: String): List<FileEntry> {
        val node = need(path)
        val base = pathParts(path).joinToString("/")
        return children(node).map { entry("$base/${it.name}", it) }
    }

    override fun open(path: String): InputStream =
        resolver.openInputStream(need(path).uri) ?: throw DeviceException("Could not open the file.")

    private fun mime(name: String) =
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

    private fun parent(path: String): Pair<Node, String> {
        val parts = pathParts(path)
        if (parts.size < 2) throw DeviceException("Give a path inside a folder.")
        val folder = need(parts.dropLast(1).joinToString("/"))
        if (!folder.folder) throw DeviceException("${folder.name} is not a folder.")
        return folder to parts.last()
    }

    override fun create(path: String): OutputStream {
        val (folder, name) = parent(path)
        if (children(folder).any { it.name == name }) throw DeviceException("$path already exists.")
        val uri = DocumentsContract.createDocument(resolver, folder.uri, mime(name), name) ?: throw DeviceException("Could not create $path.")
        return resolver.openOutputStream(uri, "w") ?: throw DeviceException("Could not write $path.")
    }

    override fun mkdir(path: String) {
        val (folder, name) = parent(path)
        DocumentsContract.createDocument(resolver, folder.uri, Document.MIME_TYPE_DIR, name) ?: throw DeviceException("Could not create the folder.")
    }

    override fun delete(path: String) {
        parent(path)
        val node = need(path)
        if (node.folder && children(node).isNotEmpty()) throw DeviceException("Only empty folders can be deleted.")
        if (!DocumentsContract.deleteDocument(resolver, node.uri)) throw DeviceException("Could not delete $path.")
    }

    override fun rename(path: String, name: String) {
        parent(path)
        DocumentsContract.renameDocument(resolver, need(path).uri, name) ?: throw DeviceException("Could not rename.")
    }

    /** Only a move to another folder under the same name is done in place; anything else is copied and checked. */
    override fun relocate(from: String, to: String): Boolean = runCatching {
        val (sourceParent, sourceName) = parent(from)
        val (targetParent, targetName) = parent(to)
        if (sourceName != targetName || sourceParent.tree != targetParent.tree) return false
        DocumentsContract.moveDocument(resolver, need(from).uri, sourceParent.uri, targetParent.uri) != null
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    override fun space(root: String): Space? {
        val tree = trees()[root] ?: return null
        // Only the phone's own storage can be measured this way.
        if (DocumentsContract.getTreeDocumentId(tree).startsWith("primary:").not()) return null
        val dir = Environment.getExternalStorageDirectory()
        return Space(dir.usableSpace, dir.totalSpace)
    }
}
