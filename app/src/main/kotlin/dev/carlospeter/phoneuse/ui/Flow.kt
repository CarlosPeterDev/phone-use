package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.PhoneUseApp
import dev.carlospeter.phoneuse.core.*

/** The order models are tried in, drawn as boxes joined by arrows: start, one box per model and key, then the end. */
@Composable
fun FlowEditor(app: PhoneUseApp) {
    val prefs by app.settings.models.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    fun setFlow(f: List<FlowNode>) = app.settings.models { it.copy(flow = f) }
    val auto = remember(prefs.providers) {
        ModelSelector.candidates(prefs.copy(flow = emptyList(), useFree = false, pinned = null, fallback = true), Need(false, tier = Tier.STRONG))
            .map { FlowNode(it.provider.id, it.model.id) }.distinct()
    }
    Body {
        Note("When a model fails, is rate limited or refuses its key, PhoneUse moves to the next box. A key that was refused rests for ten minutes; a rate-limited one for about a minute, and then it is used again.")
        if (prefs.flow.isEmpty()) {
            Panel {
                Text("Automatic order", style = MaterialTheme.typography.titleMedium)
                Note("Your providers from the top, each model with every key in turn. This is what runs now:")
                if (auto.isEmpty()) Note("Nothing yet. Add a provider first.")
                auto.forEach { Note("• " + label(prefs, it)) }
                Button({ setFlow(auto) }, enabled = auto.isNotEmpty()) { Text("Customize this flow") }
            }
        } else {
            Box(Modifier.fillMaxWidth(), Alignment.Center) { EndCap("▶  Your request") }
            prefs.flow.forEachIndexed { i, node ->
                Arrow("if it fails")
                NodeCard(prefs, node, i, prefs.flow.size, ::setFlow)
            }
            Arrow("if it fails")
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                EndCap(if (prefs.useFree) "◼  Free models, no key (see Free models)" else "◼  Stop and tell you why")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ adding = true }) { Text("Add a step") }
                OutlinedButton({ setFlow(emptyList()) }) { Text("Back to automatic") }
            }
        }
        if (adding) AddStep(prefs, { adding = false }) { setFlow(prefs.flow + it); adding = false }
    }
}

private fun label(prefs: ModelPrefs, n: FlowNode): String {
    val p = prefs.providers.firstOrNull { it.id == n.providerId }
    val key = if (p == null || p.keyless || p.keys <= 1) "" else if (n.key < 0) " · all ${p.keys} keys in turn" else " · key ${n.key + 1}"
    return "${n.modelId} · ${p?.name ?: "removed provider"}$key"
}

@Composable
private fun EndCap(text: String) = Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
    Text(text, Modifier.padding(horizontal = 18.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
}

@Composable
private fun Arrow(text: String) = Row(Modifier.fillMaxWidth().padding(start = 28.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(2.dp).height(26.dp).background(MaterialTheme.colorScheme.outline))
    Text("  ↓  $text", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun NodeCard(prefs: ModelPrefs, node: FlowNode, index: Int, size: Int, set: (List<FlowNode>) -> Unit) {
    val provider = prefs.providers.firstOrNull { it.id == node.providerId }
    fun replace(new: FlowNode) = set(prefs.flow.mapIndexed { i, n -> if (i == index) new else n })
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${index + 1}", Modifier.padding(end = 10.dp), style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f)) {
                Text(node.modelId, style = MaterialTheme.typography.titleMedium)
                Note(provider?.name ?: "This provider was removed")
            }
            Switch(node.enabled, { replace(node.copy(enabled = it)) })
        }
        if (provider != null && !provider.keyless && provider.keys > 1) {
            Choices(listOf(-1) + (0 until provider.keys), node.key, { if (it < 0) "All keys in turn" else "Key ${it + 1}" }) { replace(node.copy(key = it)) }
        }
        Row {
            IconButton({ if (index > 0) set(prefs.flow.toMutableList().apply { add(index - 1, removeAt(index)) }) }, enabled = index > 0) { Icon(Icons.Filled.KeyboardArrowUp, "Move up") }
            IconButton({ if (index < size - 1) set(prefs.flow.toMutableList().apply { add(index + 1, removeAt(index)) }) }, enabled = index < size - 1) { Icon(Icons.Filled.KeyboardArrowDown, "Move down") }
            Spacer(Modifier.weight(1f))
            IconButton({ set(prefs.flow.filterIndexed { i, _ -> i != index }) }) { Icon(Icons.Filled.Delete, "Remove this step") }
        }
    }
}

@Composable
private fun AddStep(prefs: ModelPrefs, close: () -> Unit, add: (FlowNode) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val all = prefs.providers.flatMap { p -> p.models.map { FlowNode(p.id, it.id) } }
        .filter { n -> prefs.flow.none { it.providerId == n.providerId && it.modelId == n.modelId } }
    val shown = all.filter { label(prefs, it).contains(query, true) }.take(40)
    AlertDialog(close, confirmButton = { TextButton(close) { Text("Close") } }, title = { Text("Add a step") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search") }, singleLine = true)
            if (all.isEmpty()) Note("Every model is already in the flow, or no provider has a model yet.")
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                shown.forEach { TextButton({ add(it) }) { Text(label(prefs, it).substringBefore(" · all"), maxLines = 2) } }
            }
        }
    })
}
