package dev.carlospeter.phoneuse

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import dev.carlospeter.phoneuse.ui.Page
import dev.carlospeter.phoneuse.ui.PhoneUseUi

class MainActivity : ComponentActivity() {
    private val requested = mutableStateOf<Page?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        read(intent)
        setContent { PhoneUseUi(application as PhoneUseApp, requested) }
    }

    override fun onStart() {
        super.onStart()
        (application as PhoneUseApp).opened()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    // Only chooses which screen to show; nothing can be changed or started this way.
    private fun read(intent: Intent) {
        val name = intent.getStringExtra(EXTRA_SCREEN) ?: return
        requested.value = Page.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    companion object { const val EXTRA_SCREEN = "screen" }
}
