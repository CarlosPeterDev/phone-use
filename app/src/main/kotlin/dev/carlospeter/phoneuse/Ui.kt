package dev.carlospeter.phoneuse

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The look and language the owner chose, readable from screens, overlays and notifications alike. */
object Ui {
    var theme by mutableStateOf("system")
        private set
    var arabic by mutableStateOf(false)
        private set

    fun load(context: Context) {
        val config = (context.applicationContext as App).config
        theme = config.theme
        arabic = when (config.language) {
            "ar" -> true
            "en" -> false
            else -> android.content.res.Resources.getSystem().configuration.locales[0].language == "ar"
        }
    }
}

/** [text] in the owner's language. English is the key, so anything not translated still reads. */
fun tr(text: String): String = if (Ui.arabic) Arabic.words[text] ?: text else text

/** The same for a sentence with values in it, written with %s and %d. */
fun tr(text: String, vararg values: Any?): String = tr(text).format(*values)
