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
        ToolSpec("list_files", "List a folder. An empty path lists the shared folders.", listOf(text("path", "Folder path", false))),
        ToolSpec("read_file", "Read a text file.", listOf(path)),
        ToolSpec("search_files", "Find files by name under a folder.", listOf(path, text("query", "Part of the name"))),
        ToolSpec("find_duplicates", "Find files with identical contents under a folder.", listOf(path)),
        ToolSpec("create_folder", "Create a folder.", listOf(path)),
        ToolSpec("copy_file", "Copy a file.", listOf(text("from", "Source file"), text("to", "New file path"))),
        ToolSpec("move_file", "Move a file.", listOf(text("from", "Source file"), text("to", "New file path"))),
        ToolSpec("rename_file", "Rename a file or folder.", listOf(path, text("name", "New name, without slashes"))),
        ToolSpec("delete_file", "Delete one file.", listOf(path)),
        ToolSpec("ask_user", "Ask the user a question and wait for the answer.", listOf(text("question", "The question"))),
        ToolSpec("finish", "End the task with a report.", listOf(
            Param("success", Type.BOOL, "True only if you saw on screen or in a tool result that the goal was reached"),
            text("report", "What was done, what was checked, and what was not done")
        ))
    )

    fun byName(name: String) = all.firstOrNull { it.name == name }

    private val fileTools = setOf("list_files", "read_file", "search_files", "find_duplicates", "create_folder", "copy_file", "move_file", "rename_file", "delete_file")

    fun isFileTool(name: String) = name in fileTools
}
