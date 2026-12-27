package dev.carlospeter.phoneuse.core

/** A semantic version such as 1.4.0 or 2.0.0-beta.1. */
data class Version(val major: Int, val minor: Int, val patch: Int, val pre: List<String> = emptyList()) : Comparable<Version> {
    override fun compareTo(other: Version): Int {
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch }).let { if (it != 0) return it }
        // A pre-release comes before the release it leads to.
        if (pre.isEmpty() || other.pre.isEmpty()) return other.pre.size.coerceAtMost(1) - pre.size.coerceAtMost(1)
        for (n in 0 until minOf(pre.size, other.pre.size)) {
            val a = pre[n].toIntOrNull()
            val b = other.pre[n].toIntOrNull()
            val c = when {
                a != null && b != null -> a.compareTo(b)
                a != null -> -1
                b != null -> 1
                else -> pre[n].compareTo(other.pre[n])
            }
            if (c != 0) return c
        }
        return pre.size - other.pre.size
    }

    companion object {
        private val pattern = Regex("^v?(\\d{1,6})\\.(\\d{1,6})\\.(\\d{1,6})(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$")

        fun parse(text: String): Version? {
            val m = pattern.matchEntire(text.trim()) ?: return null
            val (a, b, c, pre) = m.destructured
            return Version(a.toInt(), b.toInt(), c.toInt(), if (pre.isEmpty()) emptyList() else pre.split('.'))
        }
    }
}

/** [notes] is the release's description exactly as GitHub returned it. [skipped] holds the same for releases in between. */
data class Update(
    val version: Version, val tag: String, val notes: String, val apkUrl: String, val size: Long, val page: String,
    val published: String = "", val skipped: List<ReleaseNotes> = emptyList()
)

data class ReleaseNotes(val tag: String, val notes: String)

object Updates {
    fun latestUrl(repo: String) = "https://api.github.com/repos/$repo/releases/latest"

    /** Recent releases, so a development build marked "latest" cannot hide an official one. */
    fun listUrl(repo: String) = "https://api.github.com/repos/$repo/releases?per_page=30"

    /**
     * The update in the "latest release" reply, which alone decides what is offered. [listJson], when it could be
     * fetched, only adds the releases between the installed one and that one.
     */
    fun latest(latestJson: String, listJson: String?, repo: String, current: String): Update? {
        val update = runCatching { parse(latestJson, repo, current) }.getOrNull() ?: return null
        val between = listJson?.let { parseList(it, repo, current) }
            ?.let { listOf(ReleaseNotes(it.tag, it.notes)) + it.skipped }.orEmpty()
            .filter { note -> Version.parse(note.tag)?.let { it < update.version } == true }
        return update.copy(skipped = between)
    }

    /** The newest official update among a list of releases, or null. */
    fun parseList(json: String, repo: String, current: String): Update? {
        val newer = runCatching { Json.parse(json).asList() }.getOrDefault(emptyList())
            .mapNotNull { runCatching { parse(Json.write(it.asMap()), repo, current) }.getOrNull() }
            .sortedByDescending { it.version }
        val newest = newer.firstOrNull() ?: return null
        return newest.copy(skipped = newer.drop(1).map { ReleaseNotes(it.tag, it.notes) })
    }

    /** Whether to interrupt the owner about [update], given the release they last answered "Later" to. */
    fun shouldPrompt(update: Update, dismissed: String?): Boolean {
        val old = dismissed?.let(Version::parse) ?: return true
        return update.version > old
    }

    /**
     * The update in GitHub's "latest release" reply, or null when there is none for [current]. Only a
     * published, stable release of [repo] with an APK under that repository's own download address counts.
     */
    fun parse(json: String, repo: String, current: String): Update? {
        val release = Json.obj(json)
        if (release.bool("draft") || release.bool("prerelease")) return null
        val tag = release.str("tag_name")
        val version = Version.parse(tag) ?: return null
        if (version.pre.isNotEmpty()) return null
        val installed = Version.parse(current) ?: return null
        if (version <= installed) return null
        val prefix = "https://github.com/$repo/releases/download/"
        val apk = release["assets"].asList().map { it.asMap() }.firstOrNull {
            it.str("name").endsWith(".apk") && it.str("browser_download_url").startsWith(prefix)
        } ?: return null
        return Update(version, tag, release.str("body"), apk.str("browser_download_url"), apk.long("size"), release.str("html_url"), release.str("published_at"))
    }

    private fun normalise(digest: String) = digest.replace(":", "").trim().lowercase()

    /**
     * Whether a downloaded APK may be offered for installation: same package, signed by the key that
     * signed this installation, and by the official key when this build knows it. Android checks the
     * signature again when installing.
     */
    fun mayInstall(
        packageName: String, apkPackage: String?, installed: Set<String>, apk: Set<String>, official: String = ""
    ): Boolean {
        if (apkPackage != packageName || installed.isEmpty() || apk.isEmpty()) return false
        val theirs = apk.map(::normalise).toSet()
        if (theirs != installed.map(::normalise).toSet()) return false
        return official.isBlank() || normalise(official) in theirs
    }
}
