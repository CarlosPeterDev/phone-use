package dev.carlospeter.phoneuse.core

/** A small JSON reader and writer, so the core has no dependencies. Objects are [Map], arrays are [List]. */
object Json {
    fun parse(text: String): Any? {
        val p = Parser(text)
        val value = p.value(0)
        p.space()
        require(p.i == text.length) { "Unexpected text after JSON at character ${p.i}: \"${text.substring(p.i, minOf(text.length, p.i + 20)).map { if (it.code < 32 || it.code > 126) "\\u%04x".format(it.code) else it.toString() }.joinToString("")}\"" }
        return value
    }

    @Suppress("UNCHECKED_CAST")
    fun obj(text: String): Map<String, Any?> = parse(text) as? Map<String, Any?> ?: throw IllegalArgumentException("Not a JSON object")

    fun write(value: Any?): String = StringBuilder().also { write(value, it) }.toString()

    private fun write(v: Any?, out: StringBuilder) {
        when (v) {
            null -> out.append("null")
            is Boolean, is Int, is Long -> out.append(v)
            is Number -> v.toDouble().let { out.append(if (it.isFinite()) it.toString() else "null") }
            is Map<*, *> -> {
                out.append('{')
                v.entries.forEachIndexed { n, e ->
                    if (n > 0) out.append(',')
                    string(e.key.toString(), out); out.append(':'); write(e.value, out)
                }
                out.append('}')
            }
            is Iterable<*> -> {
                out.append('[')
                v.forEachIndexed { n, e -> if (n > 0) out.append(','); write(e, out) }
                out.append(']')
            }
            else -> string(v.toString(), out)
        }
    }

    private fun string(s: String, out: StringBuilder) {
        out.append('"')
        for (c in s) when {
            c == '"' -> out.append("\\\"")
            c == '\\' -> out.append("\\\\")
            c == '\n' -> out.append("\\n")
            c == '\r' -> out.append("\\r")
            c == '\t' -> out.append("\\t")
            c < ' ' -> out.append("\\u%04x".format(c.code))
            else -> out.append(c)
        }
        out.append('"')
    }

    private class Parser(val s: String) {
        var i = 0
        fun space() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun next(): Char { require(i < s.length) { "Unexpected end of JSON" }; return s[i++] }
        private fun expect(c: Char) { space(); require(next() == c) { "Expected '$c' at ${i - 1}" } }
        private fun peek(c: Char): Boolean { space(); return (i < s.length && s[i] == c).also { if (it) i++ } }

        fun value(depth: Int): Any? {
            require(depth < 64) { "JSON is nested too deeply" }
            space()
            require(i < s.length) { "Unexpected end of JSON" }
            return when (s[i]) {
                '{' -> {
                    i++
                    val map = LinkedHashMap<String, Any?>()
                    if (!peek('}')) while (true) {
                        space(); require(s.getOrNull(i) == '"') { "Expected a key at $i" }
                        val key = string(); expect(':'); map[key] = value(depth + 1)
                        if (!peek(',')) { expect('}'); break }
                    }
                    map
                }
                '[' -> {
                    i++
                    val list = ArrayList<Any?>()
                    if (!peek(']')) while (true) {
                        list.add(value(depth + 1))
                        if (!peek(',')) { expect(']'); break }
                    }
                    list
                }
                '"' -> string()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> number()
            }
        }

        private fun word(w: String, v: Any?): Any? { require(s.startsWith(w, i)) { "Bad JSON at $i" }; i += w.length; return v }

        private fun number(): Any {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(start, i)
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: throw IllegalArgumentException("Bad JSON at $start")
        }

        private fun string(): String {
            i++
            val out = StringBuilder()
            while (true) {
                val c = next()
                if (c == '"') return out.toString()
                if (c != '\\') { out.append(c); continue }
                when (val e = next()) {
                    'n' -> out.append('\n'); 't' -> out.append('\t'); 'r' -> out.append('\r')
                    'b' -> out.append('\b'); 'f' -> out.append('\u000c')
                    'u' -> { require(i + 4 <= s.length); out.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                    else -> out.append(e)
                }
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
internal fun Any?.asMap(): Map<String, Any?> = this as? Map<String, Any?> ?: emptyMap()
internal fun Any?.asList(): List<Any?> = this as? List<Any?> ?: emptyList()
internal fun Map<String, Any?>.str(key: String): String = this[key] as? String ?: ""
internal fun Map<String, Any?>.long(key: String): Long = (this[key] as? Number)?.toLong() ?: 0L
internal fun Map<String, Any?>.bool(key: String, default: Boolean = false): Boolean = this[key] as? Boolean ?: default
internal fun Map<String, Any?>.num(key: String): Double? = (this[key] as? Number)?.toDouble()
