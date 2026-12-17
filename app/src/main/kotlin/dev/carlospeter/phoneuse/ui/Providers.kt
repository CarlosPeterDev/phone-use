package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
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
    var adding by rememberSaveable { mutableStateOf(false) }
    Body {
        Note("Providers are tried from the top. Keys are encrypted on this phone and sent only to their own provider.")
        prefs.providers.forEachIndexed { index, provider -> ProviderPanel(app, prefs, provider, index) }
        if (adding) AddProvider(app) { adding = false }
        else Button({ adding = true }) { Text("Add a provider") }
        Panel {
            Text("Model choice", style = MaterialTheme.typography.titleMedium)
            Note("Automatic: short requests use a model marked Fast, others one marked Strong, always one with the abilities the step needs.")
            if (prefs.pinned != null) OutlinedButton({ app.settings.models { it.copy(pinned = null) } }) { Text("Using ${prefs.pinned!!.modelId} · switch to automatic") }
            SwitchRow("Fallback", "Try the next model if one fails", prefs.fallback) { on -> app.settings.models { it.copy(fallback = on) } }
        }
        Panel {
            Text("Limits per task", style = MaterialTheme.typography.titleMedium)
            Note("Steps (model replies)")
            Choices(listOf(10, 30, 60), prefs.maxSteps, { "$it" }) { v -> app.settings.models { it.copy(maxSteps = v) } }
            Note("Tokens")
            Choices(listOf(100_000L, 400_000L, 1_500_000L), prefs.maxTokensPerTask, { "${it / 1000}k" }) { v -> app.settings.models { it.copy(maxTokensPerTask = v) } }
            Note("Cost in USD, counted for models that have prices")
            Choices(listOf(0.0, 0.1, 0.5, 2.0), prefs.maxCostPerTask, { if (it == 0.0) "No money limit" else "$$it" }) { v -> app.settings.models { it.copy(maxCostPerTask = v) } }
            Note("Also set a spending limit at your provider. These limits are checked between replies.")
        }
    }
}

@Composable
private fun AddProvider(app: PhoneUseApp, done: () -> Unit) {
    var kind by rememberSaveable { mutableStateOf(ProviderKind.GEMINI) }
    var key by remember { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    Panel {
        Text("New provider", style = MaterialTheme.typography.titleMedium)
        Choices(ProviderKind.entries, kind, { it.label }) { kind = it }
        if (kind == ProviderKind.COMPATIBLE) OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Base URL (https://…/v1)") }, singleLine = true)
        OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                val id = UUID.randomUUID().toString()
                if (key.isNotBlank()) app.settings.secrets.put(id, key.trim())
                val base = if (kind == ProviderKind.COMPATIBLE) url.trim() else kind.defaultUrl
                app.settings.models { it.copy(providers = it.providers + ProviderConfig(id, kind, kind.label, base)) }
                done()
            }, enabled = if (kind == ProviderKind.COMPATIBLE) url.startsWith("https://") else key.isNotBlank()) { Text("Save") }
            TextButton(done) { Text("Cancel") }
        }
    }
}

@Composable
private fun ProviderPanel(app: PhoneUseApp, prefs: ModelPrefs, provider: ProviderConfig, index: Int) {
    val scope = rememberCoroutineScope()
    var status by remember(provider.id) { mutableStateOf("") }
    var listed by remember(provider.id) { mutableStateOf<List<Listed>>(emptyList()) }
    var query by remember(provider.id) { mutableStateOf("") }
    var key by remember(provider.id) { mutableStateOf<String?>(null) }

    fun change(new: ProviderConfig) = app.settings.models { p -> p.copy(providers = p.providers.map { if (it.id == new.id) new else it }) }

    Panel {
        SwitchRow(provider.name, provider.baseUrl, provider.enabled) { change(provider.copy(enabled = it)) }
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button({
                status = "Connecting…"
                scope.launch {
                    val result = withContext(Dispatchers.IO) { runCatching { app.tasks.client(provider).listModels() } }
                    listed = result.getOrDefault(emptyList())
                    status = result.fold({ "Connected. ${it.size} models; search and tap to add." }, { it.message ?: "Failed." })
                }
            }) { Text("Test and list models") }
        }
        if (status.isNotBlank()) Note(status)
        if (listed.isNotEmpty()) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search models, or type a model id") }, singleLine = true)
        } else {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Or type a model id") }, singleLine = true)
        }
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
        if (key == null) Row {
            TextButton({ key = "" }) { Text("Change key") }
            if (index > 0) TextButton({
                app.settings.models { p -> p.copy(providers = p.providers.toMutableList().apply { add(index - 1, removeAt(index)) }) }
            }) { Text("Move up") }
            TextButton({ app.settings.removeProvider(provider.id) }) { Text("Delete") }
        } else {
            OutlinedTextField(key!!, { key = it }, Modifier.fillMaxWidth(), label = { Text("New API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row {
                TextButton({ app.settings.secrets.put(provider.id, key!!.trim()); key = null }, enabled = key!!.isNotBlank()) { Text("Save key") }
                TextButton({ key = null }) { Text("Cancel") }
            }
        }
    }
}
