package dev.carlospeter.phoneuse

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
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        intent.getStringExtra("screen")?.let { screen.value = it }
        setContent { Root(screen.value, resumes.intValue) { screen.value = it } }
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
