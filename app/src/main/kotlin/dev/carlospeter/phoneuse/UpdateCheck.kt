package dev.carlospeter.phoneuse

import android.content.Context
import dev.carlospeter.phoneuse.core.Update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.concurrent.thread

/** The state of looking for a newer release, shared by the prompt and the update screen. */
data class CheckState(val checking: Boolean = false, val update: Update? = null, val error: String? = null, val checked: Boolean = false)

object UpdateCheck {
    val state = MutableStateFlow(CheckState())

    /** Asks GitHub in the background. A check already on its way is not doubled. */
    @Synchronized
    fun run(context: Context) {
        if (state.value.checking) return
        val app = context.applicationContext
        state.update { it.copy(checking = true, error = null) }
        thread(isDaemon = true, name = "phoneuse-update") {
            runCatching { Updater.check(app) }
                .onSuccess { state.value = CheckState(update = it, checked = true) }
                // Offline or refused: keep showing what was already known.
                .onFailure { e -> state.value = CheckState(update = runCatching { Updater.remembered(app) }.getOrNull(), error = e.message?.takeIf { it.startsWith("GitHub") } ?: "Could not reach GitHub. Check your connection.") }
        }
    }

    /** Debug builds only: shows a release without GitHub, for the emulator test. */
    internal fun show(update: Update) {
        state.value = CheckState(update = update, checked = true)
    }
}
