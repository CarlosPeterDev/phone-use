package dev.carlospeter.phoneuse.core

/** The pages the owner went through, so Back returns to the one they came from. Immutable. */
object BackStack {
    const val HOME = "home"

    /** [pages] after opening [page]. A tab starts afresh; a page already open is returned to, not stacked twice. */
    fun open(pages: List<String>, page: String, tabs: Set<String>): List<String> = when {
        page == HOME -> listOf(HOME)
        page in tabs -> listOf(HOME, page)
        page in pages -> pages.subList(0, pages.indexOf(page) + 1)
        else -> pages + page
    }

    fun back(pages: List<String>): List<String> = if (pages.size > 1) pages.dropLast(1) else listOf(HOME)

    /** The tab whose pages are showing: the last tab on the way here. */
    fun tab(pages: List<String>, tabs: Set<String>): String = pages.lastOrNull { it in tabs } ?: HOME
}
