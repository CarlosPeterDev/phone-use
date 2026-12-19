package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.PhoneUseApp
import dev.carlospeter.phoneuse.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun Providers(app: PhoneUseApp) {
    val prefs by app.settings.models.collectAsStateWithLifecycle()
    val go = LocalGo.current
    Body {
        Panel(onClick = { go(Page.FLOW) }) {
            Text("Model flow", style = MaterialTheme.typography.titleMedium)
            Note(if (prefs.flow.isEmpty()) "Automatic: your providers are tried from the top. Open the editor to choose the exact order, keys and fallbacks."
                else "${prefs.flow.count { it.enabled }} steps in your own order. Tap to edit.")
        }
        Panel(onClick = { go(Page.FREE) }) {
            val count = prefs.free.filter { it.enabled }.sumOf { it.models.size }
            Text("Free models, no key: ${if (prefs.useFree) "on" else "off"}", style = MaterialTheme.typography.titleMedium)
            Note("$count models from ${prefs.free.size} free services. Used last, when nothing with a key works. Tap to read what they can see, and to change it.")
        }
        Panel(onClick = { go(Page.LOCAL) }) {
            Text("Models on this phone", style = MaterialTheme.typography.titleMedium)
            Note("PhoneUse checks this phone and suggests the best model it can run, with nothing leaving the phone.")
        }
        Text("Your providers", style = MaterialTheme.typography.titleLarge)
        if (prefs.providers.isEmpty()) Note("None yet. Pick one from the list below, or turn on the free models.")
        prefs.providers.forEachIndexed { index, provider -> ProviderPanel(app, prefs, provider, index) }
        AddProviderList(app, prefs)
        Panel {
            Text("Model choice", style = MaterialTheme.typography.titleMedium)
            Note("Automatic: short requests use a model marked Fast, others one marked Strong, always one with the abilities the step needs.")
            if (prefs.pinned != null) OutlinedButton({ app.settings.models { it.copy(pinned = null) } }) { Text("Using ${prefs.pinned!!.modelId} · switch to automatic") }
            SwitchRow("Fallback", "Try the next model if one fails or is rate limited", prefs.fallback) { on -> app.settings.models { it.copy(fallback = on) } }
        }
        Limits(app, prefs)
    }
}

@Composable
private fun Limits(app: PhoneUseApp, prefs: ModelPrefs) {
    Panel {
        Text("Limits per task", style = MaterialTheme.typography.titleMedium)
        Note("Reaching a limit pauses the task with everything saved. Continue gives it a fresh budget. Big jobs can run as long as they need: choose No limit, or type your own number.")
        LimitEditor("Steps (model replies)", prefs.maxSteps.toDouble(), listOf(15.0, 30.0, 100.0, 300.0), "steps") { v -> app.settings.models { it.copy(maxSteps = v.toInt()) } }
        LimitEditor("Tokens", prefs.maxTokensPerTask.toDouble(), listOf(100_000.0, 400_000.0, 1_500_000.0, 6_000_000.0), "tokens") { v -> app.settings.models { it.copy(maxTokensPerTask = v.toLong()) } }
        LimitEditor("Cost in USD (only models with prices entered)", prefs.maxCostPerTask, listOf(0.1, 0.5, 2.0, 10.0), "USD") { v -> app.settings.models { it.copy(maxCostPerTask = v) } }
        if (prefs.maxSteps == 0 || prefs.maxTokensPerTask == 0L) Note("With no limit a confused agent can keep going. You can always press Stop, and you should also set a spending limit at your provider.")
        Note("PhoneUse also saves tokens by itself: older results are shortened, repeated screens are not resent, and only the newest screenshot is kept.")
    }
}

@Composable
private fun LimitEditor(title: String, current: Double, presets: List<Double>, unit: String, onChange: (Double) -> Unit) {
    var custom by rememberSaveable(title) { mutableStateOf("") }
    fun text(v: Double) = if (v == 0.0) "No limit" else if (v >= 1_000_000) "${(v / 1_000_000).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }}M" else if (v >= 1000) "${(v / 1000).toInt()}k" else if (v % 1.0 == 0.0) "${v.toInt()}" else "$v"
    Note(title)
    val options = (listOf(0.0) + presets + listOfNotNull(current.takeIf { it != 0.0 && it !in presets })).distinct()
    Choices(options, current, ::text) { onChange(it) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(custom, { custom = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, Modifier.weight(1f), label = { Text("Custom $unit") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        Button({ custom.toDoubleOrNull()?.let { onChange(it); custom = "" } }, enabled = custom.toDoubleOrNull() != null) { Text("Set") }
    }
}

@Composable
private fun AddProviderList(app: PhoneUseApp, prefs: ModelPrefs) {
    var open by rememberSaveable { mutableStateOf("") }
    Text("Add a provider", style = MaterialTheme.typography.titleLarge)
    Note("Pick one from the list. Keys are stored encrypted on this phone and sent only to their own provider.")
    Catalog.ready.forEach { ready ->
        val added = prefs.providers.any { it.name == ready.name && it.baseUrl == ready.baseUrl }
        Panel(onClick = { open = if (open == ready.id) "" else ready.id }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ready.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (ready.freeTier) AssistChip({}, { Text("Free tier") })
                if (ready.local) AssistChip({}, { Text("On this phone") })
                if (added) Text("Added ✓", color = MaterialTheme.colorScheme.secondary)
            }
            Note(ready.note)
            if (open == ready.id) AddReady(app, ready) { open = "" }
        }
    }
    Panel(onClick = { open = if (open == "custom") "" else "custom" }) {
        Text("Other (any OpenAI-compatible address)", style = MaterialTheme.typography.titleMedium)
        Note("For a service that is not listed. The address must start with https://.")
        if (open == "custom") AddCustom(app) { open = "" }
    }
}

@Composable
private fun KeyField(key: String, onChange: (String) -> Unit, label: String = "API key") =
    OutlinedTextField(key, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))

@Composable
private fun AddReady(app: PhoneUseApp, ready: ReadyProvider, done: () -> Unit) {
    var key by remember { mutableStateOf("") }
    if (ready.keyPage.isNotBlank()) Note("Get a key at ${ready.keyPage}")
    if (!ready.local) KeyField(key, { key = it })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({
            val id = UUID.randomUUID().toString()
            app.settings.models { it.copy(providers = it.providers + Catalog.provider(ready, id)) }
            if (key.isNotBlank()) app.settings.addKey(id, key)
            done()
        }, enabled = ready.local || key.isNotBlank()) { Text("Add") }
        TextButton(done) { Text("Cancel") }
    }
}

@Composable
private fun AddCustom(app: PhoneUseApp, done: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    val problem = if (url.isBlank()) null else Urls.checkBase(url)
    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
    OutlinedTextField(url, { url = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Base address, such as https://api.example.com/v1") }, singleLine = true,
        isError = problem != null, supportingText = { if (problem != null) Text(problem) })
    KeyField(key, { key = it }, "API key (leave empty if it needs none)")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({
            val id = UUID.randomUUID().toString()
            val keyless = key.isBlank()
            app.settings.models { it.copy(providers = it.providers + ProviderConfig(id, ProviderKind.COMPATIBLE, name.ifBlank { "Custom" }, url.trimEnd('/'), keyless = keyless, keys = if (keyless) 0 else 1)) }
            if (!keyless) app.settings.addKey(id, key)
            done()
        }, enabled = url.isNotBlank() && problem == null) { Text("Add") }
        TextButton(done) { Text("Cancel") }
    }
}

@Composable
private fun ProviderPanel(app: PhoneUseApp, prefs: ModelPrefs, provider: ProviderConfig, index: Int) {
    val scope = rememberCoroutineScope()
    var status by remember(provider.id) { mutableStateOf("") }
    var listed by remember(provider.id) { mutableStateOf<List<Listed>>(emptyList()) }
    var query by remember(provider.id) { mutableStateOf("") }
    var newKey by remember(provider.id) { mutableStateOf<String?>(null) }

    fun change(new: ProviderConfig) = app.settings.models { p -> p.copy(providers = p.providers.map { if (it.id == new.id) new else it }) }

    Panel {
        SwitchRow(provider.name, provider.baseUrl + if (provider.onDevice) " · on this phone" else "", provider.enabled) { change(provider.copy(enabled = it)) }
        if (!provider.keyless || provider.keys > 0) {
            Note(if (provider.keys <= 1) "1 API key" else "${provider.keys} API keys, used in turn; the next one takes over when one is refused or rate limited")
            (0 until provider.keys).forEach { i ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val tail = app.settings.secrets.getKey(provider.id, i).takeLast(4)
                    Text("Key ${i + 1}: ••••$tail", Modifier.weight(1f))
                    TextButton({ app.settings.removeKey(provider.id, i) }) { Text("Remove") }
                }
            }
        }
        provider.models.forEach { model ->
            val ref = ModelRef(provider.id, model.id)
            fun update(new: ModelConfig) = change(provider.copy(models = provider.models.map { if (it.id == new.id) new else it }))
            HorizontalDivider()
            Text(model.id)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(model.tier == Tier.FAST, { update(model.copy(tier = if (model.tier == Tier.FAST) Tier.STRONG else Tier.FAST)) }, { Text("Fast") })
                FilterChip(model.vision, { update(model.copy(vision = !model.vision)) }, { Text("Images") })
                FilterChip(model.tools, { update(model.copy(tools = !model.tools)) }, { Text("Tools") })
            }
            Row {
                TextButton({ app.settings.models { it.copy(pinned = if (it.pinned == ref) null else ref) } }) { Text(if (prefs.pinned == ref) "Pinned ✓" else "Pin") }
                TextButton({
                    change(provider.copy(models = provider.models - model))
                    if (prefs.pinned == ref) app.settings.models { it.copy(pinned = null) }
                }) { Text("Remove") }
            }
        }
        if (provider.models.isEmpty()) Note("No model yet. Tap \"Test and list models\", then pick one.")
        Button({
            status = "Connecting…"
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { app.tasks.client(provider).listModels() } }
                listed = result.getOrDefault(emptyList())
                status = result.fold({ "Connected. ${it.size} models; search and tap to add." }, { it.message ?: "Failed." })
            }
        }) { Text("Test and list models") }
        if (status.isNotBlank()) Note(status)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text(if (listed.isNotEmpty()) "Search models, or type a model id" else "Or type a model id") }, singleLine = true)
        val matches = listed.filter { it.id.contains(query, true) && provider.models.none { m -> m.id == it.id } }.take(8)
        matches.forEach { m ->
            TextButton({
                change(provider.copy(models = provider.models + ModelConfig(m.id, m.tools, m.vision, inputPrice = m.inputPrice, outputPrice = m.outputPrice)))
                query = ""
            }) { Text("+ ${m.id}" + if (m.inputPrice == 0.0 && m.outputPrice == 0.0) " (free)" else "") }
        }
        if (query.isNotBlank() && matches.none { it.id == query }) OutlinedButton({
            change(provider.copy(models = provider.models.filter { it.id != query.trim() } + ModelConfig(query.trim())))
            query = ""
        }) { Text("Add \"${query.trim()}\"") }
        HorizontalDivider()
        if (newKey == null) Row {
            if (!provider.onDevice) TextButton({ newKey = "" }) { Text("Add a key") }
            if (index > 0) TextButton({
                app.settings.models { p -> p.copy(providers = p.providers.toMutableList().apply { add(index - 1, removeAt(index)) }) }
            }) { Text("Move up") }
            TextButton({ app.settings.removeProvider(provider.id) }) { Text("Delete") }
        } else {
            KeyField(newKey!!, { newKey = it }, "Another API key for ${provider.name}")
            Row {
                TextButton({ app.settings.addKey(provider.id, newKey!!); newKey = null }, enabled = newKey!!.isNotBlank()) { Text("Save key") }
                TextButton({ newKey = null }) { Text("Cancel") }
            }
        }
    }
}
