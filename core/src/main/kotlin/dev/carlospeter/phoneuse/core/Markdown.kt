package dev.carlospeter.phoneuse.core

/** The part of GitHub's Markdown that release descriptions use, as blocks a screen can draw. */
object Markdown {
    data class Span(
        val text: String, val bold: Boolean = false, val italic: Boolean = false,
        val code: Boolean = false, val strike: Boolean = false, val link: String? = null
    )

    sealed interface Block {
        data class Heading(val level: Int, val spans: List<Span>) : Block
        data class Paragraph(val spans: List<Span>) : Block
        /** [number] is null for a bullet. [depth] counts nesting from 0. */
        data class Item(val depth: Int, val number: Int?, val spans: List<Span>) : Block
        data class Quote(val spans: List<Span>) : Block
        data class Code(val text: String) : Block
        data class Image(val url: String, val alt: String) : Block
        data object Rule : Block
    }

    private val heading = Regex("^ {0,3}(#{1,6})\\s+(.*?)\\s*#*$")
    private val bullet = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val ordered = Regex("^(\\s*)(\\d{1,9})[.)]\\s+(.*)$")
    private val rule = Regex("^ {0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val fence = Regex("^\\s*(```|~~~).*$")
    private val tableDivider = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")
    private val htmlImage = "<img\\b[^>]*>"
    private val markdownImage = "!\\[([^\\]]*)]\\(\\s*<?([^)\\s>]+)>?(?:\\s+\"[^\"]*\")?\\s*\\)"
    private val image = Regex("\\[$markdownImage]\\([^)]*\\)|$markdownImage|$htmlImage", RegexOption.IGNORE_CASE)
    private val attribute = Regex("\\b(src|alt)\\s*=\\s*(\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE)

    fun parse(text: String): List<Block> {
        val blocks = mutableListOf<Block>()
        val paragraph = StringBuilder()
        /** Where a following indented or plain line belongs: the last list item or quote. */
        var open = false

        fun flush() {
            if (paragraph.isNotBlank()) addText(blocks, paragraph.toString().trim()) { Block.Paragraph(it) }
            paragraph.clear()
        }

        val lines = text.replace("\r\n", "\n").replace(Regex("(?s)<!--.*?-->"), "").split('\n')
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                fence.matches(line) -> {
                    flush(); open = false
                    val mark = trimmed.take(3)
                    val code = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith(mark)) code += lines[i++]
                    blocks += Block.Code(code.joinToString("\n"))
                }
                trimmed.isEmpty() -> { flush(); open = false }
                heading.matches(line) -> {
                    flush(); open = false
                    val (marks, title) = heading.matchEntire(line)!!.destructured
                    addText(blocks, title) { Block.Heading(marks.length, it) }
                }
                rule.matches(line) -> { flush(); open = false; blocks += Block.Rule }
                bullet.matches(line) -> {
                    flush()
                    val (indent, body) = bullet.matchEntire(line)!!.destructured
                    val task = body.replace(Regex("^\\[ ]\\s+"), "☐ ").replace(Regex("^\\[[xX]]\\s+"), "☑ ")
                    addText(blocks, task) { Block.Item(depth(indent), null, it) }
                    open = true
                }
                ordered.matches(line) -> {
                    flush()
                    val (indent, number, body) = ordered.matchEntire(line)!!.destructured
                    addText(blocks, body) { Block.Item(depth(indent), number.toInt(), it) }
                    open = true
                }
                trimmed.startsWith(">") -> {
                    flush(); open = false
                    addText(blocks, trimmed.removePrefix(">").trim()) { Block.Quote(it) }
                }
                tableDivider.matches(line) && '|' in line -> {}
                trimmed.startsWith("|") -> {
                    flush(); open = false
                    addText(blocks, trimmed.trim('|').split('|').joinToString("  ·  ") { it.trim() }) { Block.Paragraph(it) }
                }
                // HTML wrappers such as <p align="center"> or <details> carry no text of their own.
                trimmed.matches(Regex("(?i)^</?(p|div|details|summary|br|center|picture|sub|sup)\\b[^>]*>$")) -> { flush(); open = false }
                open && line.startsWith(" ") && blocks.lastOrNull() is Block.Item -> {
                    val last = blocks.removeAt(blocks.lastIndex) as Block.Item
                    blocks += last.copy(spans = last.spans + Span(" ") + inline(trimmed))
                }
                else -> {
                    open = false
                    if (paragraph.isNotEmpty()) paragraph.append(if (paragraph.endsWith("  ")) "\n" else " ")
                    // Release descriptions often end lines like "What's new:" with no blank line after.
                    paragraph.append(line.trimStart())
                    if (trimmed.endsWith(":") || trimmed.endsWith("\\")) flush()
                }
            }
            i++
        }
        flush()
        return blocks
    }

    private fun depth(indent: String) = (indent.replace("\t", "    ").length / 2).coerceAtMost(3)

    /** Adds [text] as a block, with any images in it as blocks of their own. */
    private fun addText(into: MutableList<Block>, text: String, make: (List<Span>) -> Block) {
        var from = 0
        fun words(part: String) {
            val clean = part.replace(Regex("(?i)</?(p|div|details|summary|center|picture|sub|sup|a)\\b[^>]*>"), "").trim()
            if (clean.isNotEmpty()) into += make(inline(clean))
        }
        for (m in image.findAll(text)) {
            words(text.substring(from, m.range.first))
            picture(m.value)?.let { into += it }
            from = m.range.last + 1
        }
        words(text.substring(from))
    }

    private fun picture(source: String): Block.Image? {
        var url = ""
        var alt = ""
        if (source.startsWith("<")) {
            for (a in attribute.findAll(source)) {
                val value = a.groupValues[3].ifEmpty { a.groupValues[4] }
                if (a.groupValues[1].equals("src", true)) url = value else alt = value
            }
        } else {
            val m = Regex(markdownImage).find(source) ?: return null
            alt = m.groupValues[1]
            url = m.groupValues[2]
        }
        return if (url.startsWith("https://")) Block.Image(url, alt) else null
    }

    private val token = Regex(
        "\\\\([\\\\`*_{}\\[\\]()#+\\-.!~>|])" +                 // 1 escape
            "|`([^`]+)`" +                                       // 2 code
            "|\\[((?:[^\\[\\]]|\\[[^\\]]*])*)]\\(\\s*<?([^)\\s>]+)>?(?:\\s+\"[^\"]*\")?\\s*\\)" + // 3, 4 link
            "|<(https?://[^>\\s]+)>" +                           // 5 autolink
            "|(https?://[^\\s<>()]+[^\\s<>().,:;!?'\"*_])" +     // 6 bare link
            "|\\*\\*(?=\\S)(.+?)(?<=\\S)\\*\\*" +               // 7 bold
            "|(?<![\\w])__(?=\\S)(.+?)(?<=\\S)__(?![\\w])" +     // 8 bold
            "|~~(?=\\S)(.+?)(?<=\\S)~~" +                        // 9 strike
            "|\\*(?=[^\\s*])(.+?)(?<=[^\\s*])\\*(?!\\*)" +       // 10 italic
            "|(?<![\\w])_(?=[^\\s_])(.+?)(?<=[^\\s_])_(?![\\w])" // 11 italic
    )

    private fun safe(url: String) = url.takeIf { it.startsWith("https://") || it.startsWith("http://") }

    fun inline(text: String, style: Span = Span(""), depth: Int = 0): List<Span> {
        if (depth > 5) return listOf(style.copy(text = text))
        val out = mutableListOf<Span>()
        var from = 0
        fun plain(part: String) { if (part.isNotEmpty()) out += style.copy(text = part) }
        for (m in token.findAll(text)) {
            plain(text.substring(from, m.range.first))
            from = m.range.last + 1
            val g = m.groups
            when {
                g[1] != null -> plain(g[1]!!.value)
                g[2] != null -> out += style.copy(text = g[2]!!.value, code = true)
                g[3] != null -> out += inline(g[3]!!.value, style.copy(link = safe(g[4]!!.value)), depth + 1)
                g[5] != null -> out += style.copy(text = g[5]!!.value, link = g[5]!!.value)
                g[6] != null -> out += style.copy(text = g[6]!!.value, link = style.link ?: g[6]!!.value)
                g[7] != null -> out += inline(g[7]!!.value, style.copy(bold = true), depth + 1)
                g[8] != null -> out += inline(g[8]!!.value, style.copy(bold = true), depth + 1)
                g[9] != null -> out += inline(g[9]!!.value, style.copy(strike = true), depth + 1)
                g[10] != null -> out += inline(g[10]!!.value, style.copy(italic = true), depth + 1)
                g[11] != null -> out += inline(g[11]!!.value, style.copy(italic = true), depth + 1)
            }
        }
        plain(text.substring(from))
        return out
    }

    /** The words only, for a short preview. */
    fun preview(text: String, limit: Int = 240): String {
        val words = parse(text).mapNotNull { b ->
            when (b) {
                is Block.Heading -> b.spans.joinToString("") { it.text }
                is Block.Paragraph -> b.spans.joinToString("") { it.text }
                is Block.Item -> "• " + b.spans.joinToString("") { it.text }
                is Block.Quote -> b.spans.joinToString("") { it.text }
                else -> null
            }
        }.joinToString("\n")
        return if (words.length <= limit) words else words.take(limit).substringBeforeLast(' ') + "…"
    }
}
