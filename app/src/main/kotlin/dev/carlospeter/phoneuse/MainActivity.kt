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

class MainActivity : ComponentActivity() {
    private val screen = mutableStateOf("home")
    /** Bumped on every return to the app, so permission states are read again. */
    private val resumes = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        intent.getStringExtra("screen")?.let { screen.value = it }
        setContent {
            // The bars follow the app's theme, which may differ from the phone's.
            val night = darkNow()
            LaunchedEffect(night) {
                val clear = android.graphics.Color.TRANSPARENT
                val bars = if (night) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            Root(screen.value, resumes.intValue) { screen.value = it }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("screen")?.let { screen.value = it }
    }

    override fun onResume() {
        super.onResume()
        resumes.intValue++
    }
}
