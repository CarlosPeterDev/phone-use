package dev.carlospeter.phoneuse.core

/**
 * The only parts of a release description the app shows: What's New and Fixed. Everything else in the
 * description, and pictures, tables, badges, code and HTML inside those two sections, is left out.
 */
data class ReleaseSections(val whatsNew: String, val fixed: String) {
    val isEmpty get() = whatsNew.isEmpty() && fixed.isEmpty()

    companion object {
        private val newNames = setOf("what's new", "whats new", "new", "new features", "features")
        private val fixedNames = setOf("fixed", "fixes", "bug fixes", "fixed issues")

        private val heading = Regex("^ {0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$")
        private val fence = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")
        private val image = Regex("\\[!\\[[^\\]]*]\\([^)]*\\)]\\([^)]*\\)|!\\[[^\\]]*]\\([^)]*\\)|!\\[[^\\]]*]\\[[^\\]]*]")
        private val html = Regex("</?[A-Za-z][^>]*>")
        private val link = Regex("\\[([^\\]]*)]\\((?:[^()]|\\([^()]*\\))*\\)")

        /** 1 for What's New, 2 for Fixed, 0 for any other title. Only an exact name counts. */
        private fun which(title: String): Int {
            val name = title.replace('’', '\'').replace(Regex("[*_`]"), "").trim()
                .lowercase().removeSuffix(":").replace(Regex("\\s+in\\s+v?\\d+(\\.\\d+)*\\S*$"), "")
                .replace(Regex("^[^\\p{L}]+"), "").trim()
            return when (name) { in newNames -> 1; in fixedNames -> 2; else -> 0 }
        }

        fun parse(body: String): ReleaseSections {
            val found = arrayOf(StringBuilder(), StringBuilder(), StringBuilder())
            var section = 0
            // The heading level that opened the section; a plain "Fixed:" line counts as deeper than any heading.
            var level = 0
            var fenced: String? = null
            var comment = false
            val lines = body.replace("\r\n", "\n").replace('\r', '\n').split('\n')
            var i = -1
            while (++i < lines.size) {
                var line = lines[i]
                fenced?.let { open ->
                    val close = fence.find(line)
                    if (close != null && close.groupValues[1].startsWith(open) && close.groupValues[2].isBlank()) fenced = null
                    continue
                }
                if (comment) {
                    if ("-->" !in line) continue
                    comment = false
                    line = line.substringAfter("-->")
                }
                line = line.replace(Regex("<!--.*?-->"), "")
                if ("<!--" in line) { comment = true; line = line.substringBefore("<!--") }
                val opening = fence.find(line)
                if (opening != null) { fenced = opening.groupValues[1]; continue }

                val atx = heading.find(line)
                val underline = lines.getOrNull(i + 1)?.trim().orEmpty()
                val setext = atx == null && line.isNotBlank() && !line.trimStart().startsWith("-") && !line.trimStart().startsWith("|") &&
                    underline.length >= 3 && (underline.all { it == '=' } || underline.all { it == '-' })
                if (atx != null || setext) {
                    val depth = atx?.groupValues?.get(1)?.length ?: if (underline.startsWith("=")) 1 else 2
                    val title = atx?.groupValues?.get(2) ?: line
                    if (setext) i++
                    val kind = which(title)
                    if (kind != 0) { section = kind; level = depth }
                    else if (section != 0) {
                        // A deeper heading groups items inside the section; any other one ends it.
                        if (level in 1 until depth) found[section].append("\n**").append(clean(title)).append("**\n")
                        else section = 0
                    }
                    continue
                }
                // Older releases wrote "What's new:" and "Fixed:" as plain lines.
                val label = line.trim().takeIf { it.endsWith(":") || it.endsWith(":**") || (it.startsWith("**") && it.endsWith("**")) }
                if (label != null && !label.startsWith("-") && which(label.replace("*", "")) != 0) {
                    section = which(label.replace("*", "")); level = 7; continue
                }
                if (section == 0) continue
                val trimmed = line.trim()
                if (trimmed.matches(Regex("([-*_])(\\s*\\1){2,}"))) { section = 0; continue }
                if (trimmed.startsWith("|") || trimmed.startsWith(">")) continue
                val text = clean(line)
                // A line that was only a picture, badge or tag leaves nothing behind.
                if (text.isBlank() && line.isNotBlank()) continue
                found[section].append(text.trimEnd()).append('\n')
            }
            fun finish(s: StringBuilder) = s.toString().replace(Regex("\n{3,}"), "\n\n").trim().take(6000)
            return ReleaseSections(finish(found[1]), finish(found[2]))
        }

        /** Words only: no pictures, tags or link addresses. */
        private fun clean(line: String) = line.replace(image, "").replace(html, "").replace(link, "$1")
    }
}
