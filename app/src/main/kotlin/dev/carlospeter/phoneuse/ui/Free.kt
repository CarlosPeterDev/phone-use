package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.PhoneUseApp
import dev.carlospeter.phoneuse.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun FreeModelsScreen(app: PhoneUseApp) {
    val prefs by app.settings.models.collectAsStateWithLifecycle()
    val ui by app.settings.ui.collectAsStateWithLifecycle()
    val state by app.freeList.collectAsStateWithLifecycle()
    var url by rememberSaveable(ui.freeListUrl) { mutableStateOf(if (ui.freeListUrl == PhoneUseApp.LIST_OFF) "" else ui.freeListUrl) }
    val problem = PhoneUseApp.checkListUrl(url)
    Body {
        Panel {
            SwitchRow("Use free models when nothing else works", "Added to the end of the flow. Works with no key at all.", prefs.useFree) { on -> app.settings.models { it.copy(useFree = on) } }
            Note("Read this first: these are free public services. What you send goes to them, and some may keep it. PhoneUse therefore never uses them once a file was read or a screenshot was taken, but screen text and your request do go to them. They are slower, are sometimes busy, and are weaker than paid models on long tasks.")
        }
        Panel {
            Text("Online list", style = MaterialTheme.typography.titleMedium)
            Note("The list of free models can be updated without a new app version: PhoneUse reads a small JSON file from GitHub every time it opens, checks every field, and keeps the last good copy. The built-in address below is used unless you enter your own. Leave it empty to use the default.")
            OutlinedTextField(url, { url = it.trim() }, Modifier.fillMaxWidth(), label = { Text("https://gist.githubusercontent.com/…/raw/…") }, singleLine = true,
                isError = problem != null, supportingText = { if (problem != null) Text(problem) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ app.settings.ui { it.copy(freeListUrl = url) }; app.refreshFreeList() }, enabled = problem == null) { Text("Save and refresh") }
                if (ui.freeListUrl.isNotBlank()) TextButton({ url = ""; app.settings.ui { it.copy(freeListUrl = "") }; app.refreshFreeList() }) { Text("Use default list") }
                if (ui.freeListUrl != PhoneUseApp.LIST_OFF) TextButton({ url = ""; app.settings.ui { it.copy(freeListUrl = PhoneUseApp.LIST_OFF) }; app.refreshFreeList() }) { Text("Built-in only") }
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.message.isNotBlank()) Note(state.message)
            if (state.updated.isNotBlank()) Note("List dated ${state.updated}")
            if (state.checkedAt > 0) Note("Checked ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(state.checkedAt))}")
        }
        prefs.free.forEach { FreeProvider(app, it) }
    }
}

@Composable
private fun FreeProvider(app: PhoneUseApp, provider: ProviderConfig) {
    val scope = rememberCoroutineScope()
    var status by remember(provider.id) { mutableStateOf("") }
    var busy by remember(provider.id) { mutableStateOf(false) }
    fun change(new: ProviderConfig) = app.settings.models { m -> m.copy(free = m.free.map { if (it.id == new.id) new else it }) }
    Panel {
        SwitchRow(provider.name, "${provider.models.size} models", provider.enabled) { change(provider.copy(enabled = it)) }
        Note(provider.baseUrl)
        Note(if (provider.logsPrompts) "May keep or look at what you send." else "Its documentation says prompts are not stored.")
        if (provider.perModelRpm > 0) Note("Allows ${provider.perModelRpm} requests a minute for each model. PhoneUse spreads work across models and waits when one is full.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({
                busy = true; status = "Asking the provider for its models…"
                scope.launch {
                    val result = withContext(Dispatchers.IO) { runCatching { app.tasks.client(provider).listModels() } }
                    result.onSuccess { listed ->
                        val ids = listed.map { it.id }.toSet()
                        val kept = provider.models.filter { it.id in ids }
                        val models = if (kept.isEmpty() || provider.models.isEmpty()) listed.take(30).map { ModelConfig(it.id, it.tools, it.vision) } else kept
                        change(provider.copy(models = models))
                        status = "${listed.size} models offered. ${models.size} in use" + if (provider.models.isNotEmpty() && kept.size < provider.models.size) " (${provider.models.size - kept.size} no longer offered were removed)." else "."
                    }.onFailure { status = "Could not list models: ${it.message}" }
                    busy = false
                }
            }, enabled = !busy) { Text("Refresh models") }
            Button({
                val model = provider.models.firstOrNull() ?: run { status = "No model to try. Refresh models first."; return@Button }
                busy = true; status = "Sending a test message to ${model.id}…"
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching { app.tasks.client(provider).chat(model.id, "Answer with one short word.", listOf(Message.User("Say OK.")), emptyList()) }
                    }
                    status = result.fold({ "Answered: ${it.message.text.take(80).ifBlank { "(empty reply)" }}" }, { "Failed: ${it.message}" })
                    busy = false
                }
            }, enabled = !busy) { Text("Send a test") }
        }
        if (status.isNotBlank()) Note(status)
    }
}
