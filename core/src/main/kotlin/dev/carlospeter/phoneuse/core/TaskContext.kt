package dev.carlospeter.phoneuse.core

/** A short memory of the task in hand, so a client does not start over after a small change on screen. */
class TaskContext {
    private var goal = ""
    private val completed = ArrayList<String>()
    private var remaining = emptyList<String>()
    private val issues = ArrayList<String>()

    @Synchronized
    fun update(goal: String, completed: String, remaining: String, issue: String, clear: Boolean) {
        // A different goal is a different task.
        if (clear || (goal.isNotBlank() && this.goal.isNotBlank() && goal.trim() != this.goal)) reset()
        if (goal.isNotBlank()) this.goal = goal.trim().take(300)
        if (completed.isNotBlank()) add(this.completed, completed)
        if (remaining.isNotBlank()) this.remaining = remaining.split(';', '\n').map { it.trim().take(200) }.filter { it.isNotEmpty() }.take(15)
        if (issue.isNotBlank()) add(issues, issue)
    }

    private fun add(list: ArrayList<String>, item: String) {
        list.add(item.trim().take(200))
        while (list.size > 20) list.removeAt(0)
    }

    @Synchronized
    fun reset() {
        goal = ""
        completed.clear()
        remaining = emptyList()
        issues.clear()
    }

    @Synchronized
    fun describe(): String = if (goal.isEmpty() && completed.isEmpty() && remaining.isEmpty() && issues.isEmpty()) "" else buildString {
        if (goal.isNotEmpty()) appendLine("Goal: $goal")
        if (completed.isNotEmpty()) appendLine("Done: ${completed.joinToString("; ")}")
        if (remaining.isNotEmpty()) appendLine("Remaining: ${remaining.joinToString("; ")}")
        if (issues.isNotEmpty()) appendLine("Problems: ${issues.joinToString("; ")}")
    }.trim()
}
