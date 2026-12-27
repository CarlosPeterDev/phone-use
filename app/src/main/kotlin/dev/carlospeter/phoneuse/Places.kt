package dev.carlospeter.phoneuse

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import dev.carlospeter.phoneuse.core.Output
import dev.carlospeter.phoneuse.core.Param
import dev.carlospeter.phoneuse.core.Paths
import dev.carlospeter.phoneuse.core.Tool
import dev.carlospeter.phoneuse.core.ToolException
import dev.carlospeter.phoneuse.core.Type

/** Folders the owner chose with Android's own folder picker. Android remembers the grant until it is removed. */
object Places {
    class Folder(val name: String, val uri: Uri)
    class Entry(val id: String, val name: String, val folder: Boolean, val size: Long)

    private const val MODES = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    fun add(context: Context, tree: Uri) = context.contentResolver.takePersistableUriPermission(tree, MODES)

    fun remove(context: Context, tree: Uri) {
        runCatching { context.contentResolver.releasePersistableUriPermission(tree, MODES) }
    }

    fun list(context: Context): List<Folder> {
        val trees = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .sortedBy { it.persistedTime }.map { it.uri }
        val used = HashSet<String>()
        return trees.map { tree ->
            val id = DocumentsContract.getTreeDocumentId(tree)
            val shown = runCatching {
                context.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, id), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull() ?: id.substringAfterLast(':').ifEmpty { "Folder" }
            // Unique even when a folder's real name looks like a numbered one.
            var label = shown
            var number = 1
            while (!used.add(label)) label = "$shown (${++number})"
            Folder(label, tree)
        }
    }

    fun children(context: Context, tree: Uri, id: String): List<Entry> {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
        val found = mutableListOf<Entry>()
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)?.use {
            while (it.moveToNext()) {
                if (found.size >= 20_000) throw ToolException("too_large", "That folder has more than 20,000 items")
                found += Entry(it.getString(0), it.getString(1) ?: continue, it.getString(2) == Document.MIME_TYPE_DIR, it.getLong(3))
            }
        } ?: throw ToolException("failed", "The folder's storage provider did not answer")
        return found
    }
}

private const val MAX_TEXT = 200_000

internal fun DeviceTools.placeTools(): List<Tool> = listOf(
    Tool("picked_folders", "Files in folders the owner picked on the phone, including places such as an SD card or a cloud app. " +
        "op=folders names them; then give folder and a path inside it.",
        listOf(
            Param("op", Type.STRING, "What to do", required = true, choices = listOf("folders", "list", "read", "write", "make_folder", "delete")),
            Param("folder", Type.STRING, "A name from op=folders"),
            Param("path", Type.STRING, "Path inside that folder"),
            Param("content", Type.STRING, "Text to write")
        ), timeoutSeconds = 60) { a ->
        full()
        val folders = Places.list(context)
        val op = a.string("op")
        if (op == "folders") return@Tool Output(folders.joinToString("\n") { it.name }
            .ifEmpty { "The owner has not picked a folder. Ask them to add one on the Phone status screen in Phone Use." })
        val root = folders.firstOrNull { it.name == a.string("folder") }
            ?: throw ToolException("not_found", "No picked folder has that name. Use op=folders.")
        val tree = root.uri
        val resolver = context.contentResolver
        val parts = Paths.segments(a.string("path"))
        fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

        /** The entry at [names], or null. */
        fun find(names: List<String>): Places.Entry? {
            var at = Places.Entry(DocumentsContract.getTreeDocumentId(tree), root.name, true, 0)
            for (name in names) {
                if (!at.folder) return null
                val all = Places.children(context, tree, at.id)
                at = all.firstOrNull { it.name == name } ?: return null
            }
            return at
        }
        fun existing() = find(parts) ?: throw ToolException("not_found", "No such file or folder in ${root.name}")
        fun create(parent: Places.Entry, mime: String, name: String): Uri =
            DocumentsContract.createDocument(resolver, uri(parent.id), mime, name)
                ?: throw ToolException("failed", "That storage did not create $name")
        fun read(document: Uri): ByteArray = resolver.openInputStream(document)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_TEXT) throw ToolException("too_large", "Only text files up to 200 KB")
            }
            out.toByteArray()
        } ?: throw ToolException("failed", "The file could not be opened")

        try {
            when (op) {
                "list" -> existing().let { at ->
                    if (!at.folder) throw ToolException("bad_arguments", "That is a file. Use op=read.")
                    Output(Places.children(context, tree, at.id).sortedBy { it.name.lowercase() }.take(500)
                        .joinToString("\n") { if (it.folder) "${it.name}/" else "${it.name} (${it.size} bytes)" }.ifEmpty { "Empty." })
                }
                "read" -> existing().let { at ->
                    if (at.folder) throw ToolException("bad_arguments", "That is a folder. Use op=list.")
                    Output(String(read(uri(at.id)), Charsets.UTF_8))
                }
                "make_folder", "write" -> {
                    if (parts.isEmpty()) throw ToolException("bad_arguments", "Give path")
                    val parent = find(parts.dropLast(1))?.takeIf { it.folder }
                        ?: throw ToolException("not_found", "The folder above it does not exist. Use make_folder first.")
                    val name = parts.last()
                    val old = find(parts)
                    if (op == "make_folder") {
                        if (old == null) create(parent, Document.MIME_TYPE_DIR, name)
                        else if (!old.folder) throw ToolException("exists", "A file has that name")
                        return@Tool Output("Created $name.")
                    }
                    if (old?.folder == true) throw ToolException("exists", "A folder has that name")
                    val bytes = a.string("content").toByteArray()
                    if (bytes.size > MAX_TEXT) throw ToolException("too_large", "Only text up to 200 KB")
                    if (old != null) ask(ScreenService.running.value, "Replace the file $name in ${root.name}", "replace", "replacing files")
                    // The old file stays until the new text has been written beside it and read back.
                    val made = create(parent, "application/octet-stream", if (old == null) name else "$name.phoneuse-new")
                    val written = runCatching {
                        resolver.openOutputStream(made, "wt")!!.use { it.write(bytes) }
                        read(made).contentEquals(bytes)
                    }.getOrDefault(false)
                    if (!written) {
                        runCatching { DocumentsContract.deleteDocument(resolver, made) }
                        throw ToolException("failed", "The write could not be verified; nothing was replaced")
                    }
                    if (old != null) {
                        // The original is only set aside, and removed once the new file has its name.
                        fun rename(document: Uri, to: String) = runCatching { DocumentsContract.renameDocument(resolver, document, to) }.getOrNull()
                        val aside = rename(uri(old.id), "$name.phoneuse-old")
                        if (aside == null) {
                            runCatching { DocumentsContract.deleteDocument(resolver, made) }
                            throw ToolException("unsupported", "This storage cannot rename files, so the file was not replaced")
                        }
                        if (rename(made, name) == null) {
                            val restored = rename(aside, name) != null
                            runCatching { DocumentsContract.deleteDocument(resolver, made) }
                            throw ToolException("failed", if (restored) "The new file could not be named; the original is unchanged"
                                else "The new file could not be named. The original is in $name.phoneuse-old")
                        }
                        runCatching { DocumentsContract.deleteDocument(resolver, aside) }
                    }
                    Output("Saved $name in ${root.name}.")
                }
                else -> {
                    if (parts.isEmpty()) throw ToolException("blocked", "The picked folder itself cannot be deleted")
                    val at = existing()
                    ask(ScreenService.running.value, "Delete ${if (at.folder) "the folder and everything in it: " else "the file "}${at.name} in ${root.name}",
                        "delete", "deleting files and folders")
                    if (!DocumentsContract.deleteDocument(resolver, uri(at.id))) throw ToolException("failed", "Could not delete it")
                    Output("Deleted.")
                }
            }
        } catch (e: ToolException) {
            throw e
        } catch (e: Exception) {
            throw ToolException("failed", "${root.name} could not be used: ${e.message ?: e.javaClass.simpleName}")
        }
    }
)
