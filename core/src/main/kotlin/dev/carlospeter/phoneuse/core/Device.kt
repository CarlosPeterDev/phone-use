package dev.carlospeter.phoneuse.core

/** One control on screen. Coordinates run from 0 to 1000 across the screen, whatever its pixel size. */
data class Element(
    val id: Int,
    val label: String,
    val role: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val password: Boolean = false
) {
    val x get() = (left + right) / 2
    val y get() = (top + bottom) / 2
    fun contains(px: Int, py: Int) = px in left..right && py in top..bottom
}

/** [app] is the package in front, or null when it cannot be told. */
data class Screen(val app: String?, val elements: List<Element>, val note: String = "")

data class AppInfo(val packageName: String, val label: String)

enum class Key { BACK, HOME, RECENTS, NOTIFICATIONS, ENTER }

enum class Direction { UP, DOWN, LEFT, RIGHT }

enum class Mode(val label: String) { REAL("Real screen"), VIRTUAL("Virtual display") }

/** Thrown with a message fit to show the user and the model. */
class DeviceException(message: String) : Exception(message)

/** A screen that can be seen and touched: the phone's own, or a private virtual display. */
interface DeviceBackend {
    val mode: Mode

    /** Why this mode cannot be used right now, or null when it can. */
    fun unavailableReason(): String?

    suspend fun currentApp(): String?
    suspend fun listApps(): List<AppInfo>
    suspend fun openApp(packageName: String)
    suspend fun openLink(url: String)
    suspend fun screen(): Screen
    suspend fun screenshot(): Image
    suspend fun tap(x: Int, y: Int, long: Boolean)
    suspend fun scroll(direction: Direction, area: Element?)
    suspend fun typeText(element: Element?, text: String)
    suspend fun key(key: Key)
}

/** Files inside folders the user chose to share. Paths look like "Downloads/reports/a.pdf". */
interface FileBackend {
    fun list(path: String): String
    fun read(path: String): String
    fun search(path: String, query: String): String
    fun duplicates(path: String): String
    fun createFolder(path: String)
    fun copy(from: String, to: String)
    fun move(from: String, to: String)
    fun rename(path: String, name: String)
    fun delete(path: String)
}
