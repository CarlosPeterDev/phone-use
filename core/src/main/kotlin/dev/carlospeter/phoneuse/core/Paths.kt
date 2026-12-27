package dev.carlospeter.phoneuse.core

/** Paths inside a folder the owner picked: names only, never a way out of it. */
object Paths {
    fun segments(path: String): List<String> {
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.size > 20 || parts.any { it == ".." || it.length > 255 || '\u0000' in it }) {
            throw ToolException("blocked", "Give a path inside the folder, without ..")
        }
        return parts
    }
}
