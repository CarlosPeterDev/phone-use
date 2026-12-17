package dev.carlospeter.phoneuse.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.carlospeter.phoneuse.R

private val pages = listOf(
    "Your phone, in plain words" to "Say what you need. PhoneUse plans the steps, operates apps and files, checks the result and reports back.",
    "You stay in control" to "Choose what is allowed, what needs your yes and what is never allowed. Watch every step, and pause or stop at any time.",
    "Know what leaves your phone" to "You bring your own AI key. During a task, your request and the screen text, pictures or files it needs are sent to that provider. There is no PhoneUse server and no analytics."
)

@Composable
fun Onboarding(done: () -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(144.dp).clip(RoundedCornerShape(40.dp)).background(Brush.linearGradient(listOf(Color(0xFF6C5CE7), Color(0xFF1B1D3A))))) {
            Image(painterResource(R.drawable.ic_foreground), null, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(36.dp))
        AnimatedContent(index, label = "intro") { i ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(pages[i].first, style = MaterialTheme.typography.headlineMedium)
                Note(pages[i].second)
            }
        }
        Spacer(Modifier.weight(1.4f))
        Button({ if (index == pages.lastIndex) done() else index++ }, Modifier.fillMaxWidth()) { Text(if (index == pages.lastIndex) "Get started" else "Next") }
    }
}
