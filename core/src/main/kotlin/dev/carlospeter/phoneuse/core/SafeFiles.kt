package dev.carlospeter.phoneuse.core

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** File changes that leave either the old content or the new, never half of it. */
object SafeFiles {
    private fun temporary(target: File) = File(target.absoluteFile.parentFile, ".pu-${System.nanoTime()}.part")

    private fun replace(from: File, target: File) {
        if (!from.renameTo(target)) throw IOException("Could not put ${target.name} in place")
    }

    fun write(target: File, text: String) {
        val part = temporary(target)
        try {
            part.writeText(text)
            replace(part, target)
        } finally {
            part.delete()
        }
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copyFile(from: File, to: File) {
        from.inputStream().use { input -> to.outputStream().use { input.copyTo(it, 65536) } }
        if (from.length() != to.length() || sha256(from) != sha256(to)) throw IOException("The copy of ${from.name} does not match the original")
    }

    /** Copies a file or folder to a new [target], checking every file. Nothing appears at [target] unless all of it does. */
    fun copy(from: File, target: File) {
        if (target.exists()) throw IOException("Something is already at the destination")
        val needed = from.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        target.absoluteFile.parentFile?.mkdirs()
        val free = target.absoluteFile.parentFile?.usableSpace ?: 0
        if (free in 1 until needed) throw IOException("Not enough free space: $needed bytes needed, $free free")
        val part = temporary(target)
        try {
            if (from.isDirectory) {
                for (entry in from.walkTopDown().onFail { f, e -> throw IOException("Cannot read ${f.name}: ${e.message}") }) {
                    if (Thread.currentThread().isInterrupted) throw IOException("The copy was cancelled")
                    val to = if (entry == from) part else File(part, entry.relativeTo(from).path)
                    if (entry.isDirectory) { if (!to.mkdirs() && !to.isDirectory) throw IOException("Could not create ${to.name}") } else copyFile(entry, to)
                }
            } else copyFile(from, part)
            replace(part, target)
        } finally {
            part.deleteRecursively()
        }
    }
}
