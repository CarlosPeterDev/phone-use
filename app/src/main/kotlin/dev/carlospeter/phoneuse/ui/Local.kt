package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.LocalModelStore
import dev.carlospeter.phoneuse.PhoneUseApp
import dev.carlospeter.phoneuse.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LocalModelsScreen(app: PhoneUseApp) {
    val context = LocalContext.current
    val models by app.localModels.collectAsStateWithLifecycle()
    val device = remember { LocalModelStore.scan(context) }
    val advice = remember(models) { LocalModels.recommend(device, models, needVision = false) }
    Body {
        Panel {
            Text("This phone", style = MaterialTheme.typography.titleMedium)
            Note("${device.chip.ifBlank { "Unknown chip" }} · ${device.cores} cores · ${"%.1f".format(device.ramMb / 1000.0)} GB memory (${device.tier}) · ${"%.1f".format(device.freeStorageMb / 1000.0)} GB free · Android API ${device.sdk}")
        }
        Panel {
            Text("Suggestion", style = MaterialTheme.typography.titleMedium)
            Text(advice.text)
            Note("Models of this size are much weaker than online ones at long, multi-step tasks, and the first answer takes several seconds to load. Use them for private, short jobs.")
        }
        models.forEach { m -> ModelRow(app, m, recommended = (advice as? LocalModels.Advice.Suggest)?.model?.id == m.id, fits = m.minRamMb <= device.ramMb) }
        Panel {
            Text("About running on the phone", style = MaterialTheme.typography.titleMedium)
            Note("Downloaded files stay in PhoneUse's private storage and can be deleted here. A model running on this phone never sends anything out, and once it has read a file's contents no online model is allowed to continue that task. " +
                "Running a downloaded model needs the on-device engine; until it is available in this build, you can also point PhoneUse at a local server such as Ollama in Termux (add it under Models and providers).")
        }
    }
}

@Composable
private fun ModelRow(app: PhoneUseApp, m: LocalModel, recommended: Boolean, fits: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var done by remember(m.id) { mutableStateOf(LocalModelStore.downloaded(context, m)) }
    var progress by remember(m.id) { mutableStateOf<Float?>(null) }
    var message by remember(m.id) { mutableStateOf("") }
    var cancel by remember(m.id) { mutableStateOf(false) }
    Panel {
        Row {
            Text(m.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (recommended) AssistChip({}, { Text("Suggested") })
        }
        Note("${"%.1f".format(m.sizeMb / 1000.0)} GB · needs ${m.minRamMb / 1000} GB memory · ${if (m.vision) "sees images · " else ""}${m.license}")
        Note(m.note)
        if (!fits) Note("This phone has less memory than this model asks for. It may not run.")
        progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()) }
        if (message.isNotBlank()) Note(message)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (done) {
                Text("Downloaded ✓", color = MaterialTheme.colorScheme.secondary)
                TextButton({ LocalModelStore.delete(context, m); done = false }) { Text("Delete") }
            } else if (progress == null) Button({
                cancel = false; progress = 0f; message = ""
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { LocalModelStore.download(context, m, { p -> progress = p }, { cancel }) } }
                    progress = null
                    done = LocalModelStore.downloaded(context, m)
                    message = r.exceptionOrNull()?.message ?: "Downloaded."
                }
            }) { Text("Download over Wi-Fi") } else OutlinedButton({ cancel = true }) { Text("Pause download") }
        }
    }
}
