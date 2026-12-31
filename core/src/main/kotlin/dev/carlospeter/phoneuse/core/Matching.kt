package dev.carlospeter.phoneuse.core

/** What a search by name came to. [Many] is returned instead of guessing which one was meant. */
sealed class Match {
    data class One(val index: Int) : Match()
    data class Many(val indices: List<Int>) : Match()
    object None : Match()
}

object Matching {
    private fun plain(s: String) = s.lowercase().replace(Regex("\\s+"), " ").trim()

    /** The best tier that matches anything wins: the same words, then the start, then a word's start, then anywhere. */
    private fun rank(label: String, wanted: String): Int {
        val l = plain(label)
        return when {
            l == wanted || l.replace(" ", "") == wanted.replace(" ", "") -> 0
            l.startsWith(wanted) -> 1
            l.split(' ', '-', '_', '.', ':', '(', ',').any { it.startsWith(wanted) } -> 2
            wanted in l -> 3
            else -> -1
        }
    }

    private fun best(ranks: List<Int>): Match {
        val top = ranks.filter { it >= 0 }.minOrNull() ?: return Match.None
        val found = ranks.indices.filter { ranks[it] == top }
        return if (found.size == 1) Match.One(found[0]) else Match.Many(found)
    }

    /** An app by its name or package, from [apps] as name to package. */
    fun app(apps: List<Pair<String, String>>, wanted: String): Match {
        val w = plain(wanted)
        if (w.isEmpty()) return Match.None
        apps.indexOfFirst { it.second.equals(w, true) }.let { if (it >= 0) return Match.One(it) }
        return best(apps.map { rank(it.first, w) })
    }

    /** A control by the words on it. When only some of the equal matches can be pressed, those are meant. */
    fun control(labels: List<String>, pressable: List<Boolean>, wanted: String): Match {
        val w = plain(wanted)
        if (w.isEmpty()) return Match.None
        val found = best(labels.map { rank(it, w) })
        if (found !is Match.Many) return found
        val able = found.indices.filter { pressable.getOrElse(it) { false } }
        return when (able.size) {
            0 -> found
            1 -> Match.One(able[0])
            else -> Match.Many(able)
        }
    }
}
