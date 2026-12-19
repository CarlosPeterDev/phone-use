package dev.carlospeter.phoneuse.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.PhoneUseApp
import dev.carlospeter.phoneuse.R

private const val STEPS = 5

/** Five short steps: what it is, what leaves the phone, which AI to use, the permissions, and go. [done] gets the page to open next. */
@Composable
fun Onboarding(app: PhoneUseApp, done: (Page?) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var choice by rememberSaveable { mutableStateOf("free") }
    val models by app.settings.models.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator({ (step + 1f) / STEPS }, Modifier.weight(1f).clip(RoundedCornerShape(50)))
            Text("${step + 1}/$STEPS", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AnimatedContent(step, label = "step") { i ->
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when (i) {
                        0 -> {
                            Box(Modifier.size(96.dp).clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(Color(0xFF6C5CE7), Color(0xFF1B1D3A))))) {
                                Image(painterResource(R.drawable.ic_foreground), null, Modifier.fillMaxSize())
                            }
                            Text("Your phone, in plain words", style = MaterialTheme.typography.headlineMedium)
                            Note("Tell PhoneUse what you need. It plans small steps, operates apps and files, checks the result and tells you what it did, and what it could not verify.")
                            Panel { Text("You see everything", style = MaterialTheme.typography.titleMedium); Note("A floating bar over other apps shows the step in progress, with Pause and Stop. Every step is saved in the task history.") }
                        }
                        1 -> {
                            Text("What leaves your phone", style = MaterialTheme.typography.headlineMedium)
                            Panel { Text("Only to the AI you pick", style = MaterialTheme.typography.titleMedium); Note("Your request and the screen text, pictures or files a step needs are sent to the model. There is no PhoneUse server and no analytics.") }
                            Panel { Text("You decide what is allowed", style = MaterialTheme.typography.titleMedium); Note("Each kind of action is Allowed, Ask or Never. Never always wins. Sensitive actions show exactly what will happen before you approve.") }
                            Panel { Text("Open source", style = MaterialTheme.typography.titleMedium); Note("The code is public under the MIT licence, and every release is signed with one stable key you can verify.") }
                        }
                        2 -> {
                            Text("Which AI should it use?", style = MaterialTheme.typography.headlineMedium)
                            Note("You can change this any time, and use several: PhoneUse falls back from one to the next.")
                            ChoiceCard("free", choice, "Free models, no account", "Starts right away with no key. These are free public services: they are slower, may be busy, and can see what is sent to them. PhoneUse never uses them once files or screenshots are involved.") { choice = it }
                            ChoiceCard("key", choice, "My own API key", "Best quality. Gemini and OpenRouter have free tiers; you can add several keys and PhoneUse rotates them when one hits a limit.") { choice = it }
                            ChoiceCard("later", choice, "Decide later", "Look around first.") { choice = it }
                        }
                        3 -> {
                            Text("Permissions", style = MaterialTheme.typography.headlineMedium)
                            Note("Android keeps these switches. Each shows Allowed once you have turned it on, and they update when you come back.")
                            permissionRows(app).filter { it.required || it.title.startsWith("Battery") }.forEach { StatusRow(it) }
                            PlayProtectNote()
                        }
                        else -> {
                            Text("You are ready", style = MaterialTheme.typography.headlineMedium)
                            Note("Try one of these in the chat:")
                            listOf("Open Settings and tell me how much storage is free", "Find duplicate files in my Download folder", "Open my email and list what needs a reply")
                                .forEach { Panel { Text("“$it”") } }
                            Note(if (models.providers.none { it.models.isNotEmpty() } && !models.useFree) "No AI is set up yet: add one under Settings, Models and providers." else "An AI is set up.")
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > 0) OutlinedButton({ step-- }) { Text("Back") }
            Spacer(Modifier.weight(1f))
            Button({
                if (step == 2) app.settings.models { it.copy(useFree = choice == "free") }
                if (step == STEPS - 1) done(if (choice == "key" && app.settings.models.value.providers.isEmpty()) Page.PROVIDERS else null) else step++
            }) { Text(if (step == STEPS - 1) "Get started" else "Next") }
        }
    }
}

@Composable
private fun ChoiceCard(id: String, selected: String, title: String, text: String, onSelect: (String) -> Unit) {
    Panel(onClick = { onSelect(id) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(id == selected, { onSelect(id) })
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Note(text)
    }
}
