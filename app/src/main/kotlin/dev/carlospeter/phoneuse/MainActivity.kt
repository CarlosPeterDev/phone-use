package dev.carlospeter.phoneuse

import androidx.compose.runtime.LaunchedEffect
import dev.carlospeter.phoneuse.ui.darkNow
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import dev.carlospeter.phoneuse.ui.Root
import dev.carlospeter.phoneuse.ui.TABS
import dev.carlospeter.phoneuse.core.BackStack

class MainActivity : ComponentActivity() {
    private val pages = mutableStateOf(listOf(BackStack.HOME))
    /** Bumped on every return to the app, so permission states are read again. */
    private val resumes = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pages.value = savedInstanceState?.getStringArrayList("pages")?.toList() ?: pages.value
        // Only on a fresh start: after a rotation the saved pages are newer than the intent that opened the app.
        if (savedInstanceState == null) intent.getStringExtra("screen")?.let(::open)
        setContent {
            // The bars follow the app's theme, which may differ from the phone's.
            val night = darkNow()
            LaunchedEffect(night) {
                val clear = android.graphics.Color.TRANSPARENT
                val bars = if (night) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            Root(pages.value, resumes.intValue, ::open) { pages.value = BackStack.back(pages.value) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("screen")?.let(::open)
    }

    private fun open(page: String) {
        pages.value = BackStack.open(pages.value, page, TABS)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("pages", ArrayList(pages.value))
    }

    override fun onResume() {
        super.onResume()
        resumes.intValue++
    }
}
