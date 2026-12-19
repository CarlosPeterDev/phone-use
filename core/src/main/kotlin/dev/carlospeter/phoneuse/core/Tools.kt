package dev.carlospeter.phoneuse.core

enum class Type(val json: String) { STRING("string"), INT("integer"), BOOL("boolean") }

data class Param(val name: String, val type: Type, val description: String, val required: Boolean = true, val options: List<String> = emptyList())

class ToolSpec(val name: String, val description: String, val params: List<Param> = emptyList()) {
    fun schema(strict: Boolean = true): Map<String, Any?> = buildMap {
        put("type", "object")
        put("properties", params.associate { p ->
            p.name to buildMap {
                put("type", p.type.json)
                put("description", p.description)
                if (p.options.isNotEmpty()) put("enum", p.options)
            }
        })
        put("required", params.filter { it.required }.map { it.name })
        if (strict) put("additionalProperties", false)
    }

    /** The arguments with their types checked, or an [IllegalArgumentException] saying what is wrong. */
    fun validate(args: Map<String, Any?>): Map<String, Any> {
        val unknown = args.keys - params.map { it.name }.toSet()
        require(unknown.isEmpty()) { "Unknown argument: ${unknown.joinToString()}" }
        return buildMap {
            for (p in params) {
                val raw = args[p.name]
                if (raw == null) {
                    require(!p.required) { "Missing argument: ${p.name}" }
                    continue
                }
                val value: Any = when (p.type) {
                    Type.STRING -> raw as? String ?: throw IllegalArgumentException("${p.name} must be text")
                    Type.BOOL -> raw as? Boolean ?: throw IllegalArgumentException("${p.name} must be true or false")
                    Type.INT -> (raw as? Number)?.toDouble()?.takeIf { it % 1.0 == 0.0 }?.toInt()
                        ?: throw IllegalArgumentException("${p.name} must be a whole number")
                }
                if (value is String) {
                    require(value.length <= 5000) { "${p.name} is too long" }
                    require(!p.required || value.isNotBlank()) { "${p.name} is empty" }
                    require(p.options.isEmpty() || value in p.options) { "${p.name} must be one of ${p.options.joinToString()}" }
                }
                put(p.name, value)
            }
        }
    }
}

/** The whole set of things a model can ask for. There is deliberately no way to run a command. */
object Tools {
    private fun text(name: String, description: String, required: Boolean = true) = Param(name, Type.STRING, description, required)
    private fun int(name: String, description: String, required: Boolean = true) = Param(name, Type.INT, description, required)
    private val path = text("path", "Path starting with a shared folder name, such as Download/photos")

    val all = listOf(
        ToolSpec("list_apps", "List installed apps with their package names."),
        ToolSpec("open_app", "Open an installed app.", listOf(text("package", "Package name from list_apps"))),
        ToolSpec("open_link", "Open an https link, or a mailto:, tel: or geo: address.", listOf(text("url", "The address"))),
        ToolSpec("get_screen", "Read the controls and text on the screen. Each has an element id and a position from 0 to 1000."),
        ToolSpec("capture_screen", "Take a picture of the screen. Use it when get_screen is not enough."),
        ToolSpec("tap", "Tap a control by element id, or a point by x and y from 0 to 1000.", listOf(
            int("element", "Element id from the latest screen", false), int("x", "0 to 1000", false), int("y", "0 to 1000", false)
        )),
        ToolSpec("long_press", "Press and hold a control or point.", listOf(
            int("element", "Element id from the latest screen", false), int("x", "0 to 1000", false), int("y", "0 to 1000", false)
        )),
        ToolSpec("scroll", "Scroll to see more in a direction.", listOf(
            Param("direction", Type.STRING, "Where to look next", options = listOf("up", "down", "left", "right")),
            int("element", "Id of a scrollable area", false)
        )),
        ToolSpec("type_text", "Replace the contents of a text field.", listOf(
            text("text", "What to write"), int("element", "Id of the field; omit for the focused one", false),
            Param("submit", Type.BOOL, "Press enter afterwards", false)
        )),
        ToolSpec("press_key", "Press a navigation key.", listOf(
            Param("key", Type.STRING, "Which key", options = Key.entries.map { it.name.lowercase() })
        )),
        ToolSpec("wait", "Wait for the screen to settle.", listOf(int("seconds", "1 to 30"))),
        ToolSpec("find_on_screen", "Find controls whose text contains a phrase, without reading the whole screen. Cheaper than get_screen.", listOf(text("text", "Part of the label"))),
        ToolSpec("tap_text", "Tap the control with this visible text (exact text preferred). Fails and lists the choices if several match.", listOf(text("text", "The label to tap"))),
        ToolSpec("wait_for_text", "Wait until some text appears on the screen, up to a number of seconds.", listOf(text("text", "Part of a label"), int("seconds", "1 to 30"))),
        ToolSpec("get_time", "The current date, time and time zone of this phone."),
        ToolSpec("phone_info", "Battery level, charging, network, free storage and Android version."),
        ToolSpec("fetch_url", "Download a public https web page as plain text (first part only). The user is asked first.", listOf(text("url", "https address"))),
        ToolSpec("list_files", "List a folder. An empty path lists the storage you may use.", listOf(text("path", "Folder path", false))),
        ToolSpec("read_file", "Read a text file. Its contents are sent to you.", listOf(path)),
        ToolSpec("file_info", "Size, date, type and SHA-256 of one file, without sending its contents.", listOf(path)),
        ToolSpec("compare_files", "Check whether two files have identical contents.", listOf(text("first", "A file"), text("second", "Another file"))),
        ToolSpec("search_files", "Find files under a folder. All filters are optional and combine.", listOf(
            text("path", "Folder; empty for everything", false), text("query", "Words that must appear in the path", false),
            Param("type", Type.STRING, "Kind of file", false, Category.entries.map { it.name.lowercase() }),
            int("min_mb", "At least this many megabytes", false), int("newer_than_days", "Changed in the last N days", false),
            int("older_than_days", "Not changed for N days", false)
        )),
        ToolSpec("find_duplicates", "Find files with identical contents (by SHA-256) under a folder.", listOf(path)),
        ToolSpec("storage_report", "What takes up space under a folder: by type, by folder, largest files.", listOf(path)),
        ToolSpec("create_folder", "Create a folder.", listOf(path)),
        ToolSpec("copy_file", "Copy one file; the copy is verified.", listOf(text("from", "Source file"), text("to", "New file path"))),
        ToolSpec("move_file", "Move one file.", listOf(text("from", "Source file"), text("to", "New file path"))),
        ToolSpec("rename_file", "Rename a file or folder.", listOf(path, text("name", "New name, without slashes"))),
        ToolSpec("delete_file", "Move one file to the trash, or remove an empty folder.", listOf(path)),
        ToolSpec("move_files", "Move many files into one folder. The user sees the list first.", listOf(text("paths", "One file path per line"), text("to", "Destination folder"))),
        ToolSpec("delete_files", "Move many files to the trash. The user sees the list first.", listOf(text("paths", "One file path per line"))),
        ToolSpec("organize_folder", "Sort the loose files of a folder into subfolders. The user sees the plan first.", listOf(
            path, Param("by", Type.STRING, "Group by", options = listOf("type", "month"))
        )),
        ToolSpec("batch_rename", "Rename every file in a folder to prefix-001, prefix-002 and so on, oldest first.", listOf(path, text("prefix", "Start of the new names"))),
        ToolSpec("compress", "Make a zip archive of a file or folder, for example as a backup.", listOf(path, text("to", "New .zip path"))),
        ToolSpec("extract", "Extract a zip archive into a new folder.", listOf(path, text("to", "New folder path"))),
        ToolSpec("list_trash", "Files in the trash, with the id needed to restore each."),
        ToolSpec("restore_file", "Put a file from the trash back.", listOf(text("id", "Id from list_trash"))),
        ToolSpec("empty_trash", "Permanently delete everything in the trash. Cannot be undone."),
        ToolSpec("app_storage", "How much storage each app uses."),
        ToolSpec("adb_inspect", "Read-only look through the ADB shell at shared storage (/sdcard/…) and packages. Only if the user set up ADB.", listOf(
            Param("what", Type.STRING, "What to look at", options = AdbCommands.Read.entries.map { it.name.lowercase() }),
            text("target", "A /sdcard path, or a package name for package_info", false)
        )),
        ToolSpec("adb_change", "Change shared storage through the ADB shell. Permanent: there is no trash here.", listOf(
            Param("action", Type.STRING, "What to do", options = AdbCommands.Change.entries.map { it.name.lowercase() }),
            text("path", "A /sdcard path"), text("to", "Destination for copy and move", false)
        )),
        ToolSpec("save_note", "Keep a short fact for the rest of the task (a path, a name, a number, what is done so far). Older results are shortened, notes are not.", listOf(text("note", "One short line"))),
        ToolSpec("ask_user", "Ask the user a question and wait for the answer.", listOf(text("question", "The question"))),
        ToolSpec("finish", "End the task with a report.", listOf(
            Param("success", Type.BOOL, "True only if you saw on screen or in a tool result that the goal was reached"),
            text("report", "What was done, what was checked, and what was not done")
        ))
    )

    fun byName(name: String) = all.firstOrNull { it.name == name }

    private val fileTools = all.map { it.name }.run { subList(indexOf("list_files"), indexOf("adb_change") + 1).toSet() }

    fun isFileTool(name: String) = name in fileTools
}
