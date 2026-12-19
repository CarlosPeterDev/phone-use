package dev.carlospeter.phoneuse.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.PhoneUseApp
import dev.carlospeter.phoneuse.Waiting
import dev.carlospeter.phoneuse.core.*
import dev.carlospeter.phoneuse.device.ScreenService
import java.text.DateFormat
import java.util.Date

private fun whenText(time: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))

@Composable
fun Chat(app: PhoneUseApp, open: (String) -> Unit, go: (Page) -> Unit) {
    val tasks by app.tasks.tasks.collectAsStateWithLifecycle()
    val running by app.tasks.running.collectAsStateWithLifecycle()
    val models by app.settings.models.collectAsStateWithLifecycle()
    val ui by app.settings.ui.collectAsStateWithLifecycle()
    val screenOn by ScreenService.running.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var attachment by remember { mutableStateOf<Uri?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { attachment = it }
    val conversation = tasks.take(20).reversed()
    val list = rememberLazyListState()
    LaunchedEffect(conversation.size, conversation.lastOrNull()?.steps?.size) {
        if (conversation.isNotEmpty()) list.animateScrollToItem(conversation.size - 1, Int.MAX_VALUE / 2)
    }
    val ready = models.providers.any { it.enabled && it.models.isNotEmpty() } || (models.useFree && models.free.any { it.enabled && it.models.isNotEmpty() })
    val update by app.update.collectAsStateWithLifecycle()

    fun send() {
        val images = attachment?.let { listOfNotNull(readImage(context, it)) } ?: emptyList()
        if (app.tasks.start(text, images)) { text = ""; attachment = null }
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            update?.let { found ->
                item {
                    Panel(onClick = { go(Page.ABOUT) }) {
                        Text("PhoneUse ${found.version.major}.${found.version.minor}.${found.version.patch} is available", style = MaterialTheme.typography.titleMedium)
                        Note("Tap to read what changed and install it. The download is checked against the official signing key first.")
                    }
                }
            }
            if (!ready) item {
                Panel(onClick = { go(Page.PROVIDERS) }) {
                    Text("Choose an AI to use", style = MaterialTheme.typography.titleMedium)
                    Note("Add your own API key, or turn on the free models that need no account. Tap here.")
                }
            }
            if (ui.mode == Mode.REAL && screenOn == null) item {
                Panel(onClick = { go(Page.SETUP) }) {
                    Text("Screen control is not allowed yet", style = MaterialTheme.typography.titleMedium)
                    Note("Allow it so PhoneUse can operate apps. File tasks work without it. Tap to see every permission.")
                }
            }
            if (conversation.isEmpty()) item {
                Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("What should your phone do?", style = MaterialTheme.typography.headlineMedium)
                    Note("Examples:")
                    listOf("Open Settings and tell me how much storage is free", "Find duplicate files in my Download folder",
                        "Open my email and list what needs a reply").forEach { SuggestionChip({ text = it }, { Text(it) }) }
                }
            }
            items(conversation, key = { it.id }) { task -> Exchange(app, task, task.id == running, open) }
        }
        attachment?.let { AssistChip({ attachment = null }, { Text("Image attached · remove") }, Modifier.padding(horizontal = 16.dp)) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Note(models.pinned?.modelId ?: "Automatic model")
            Spacer(Modifier.weight(1f))
            Mode.entries.forEach { mode ->
                FilterChip(ui.mode == mode, { app.settings.ui { it.copy(mode = mode) } }, { Text(mode.label) }, Modifier.padding(start = 6.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Bottom) {
            IconButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Icon(Icons.Filled.Add, "Attach an image")
            }
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("Ask PhoneUse to…") }, maxLines = 5, shape = RoundedCornerShape(24.dp))
            if (running == null) IconButton(::send, enabled = text.isNotBlank()) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
            else TextButton({ app.tasks.stop(running!!) }) { Text("Stop") }
        }
    }
}

private fun readImage(context: android.content.Context, uri: Uri): Image? = runCatching {
    val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
    val bitmap = android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        val long = maxOf(info.size.width, info.size.height)
        if (long > 1280) decoder.setTargetSampleSize((long + 1279) / 1280)
    }
    val out = java.io.ByteArrayOutputStream()
    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
    Image(android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP))
}.getOrNull()

@Composable
private fun Exchange(app: PhoneUseApp, task: Task, active: Boolean, open: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(Modifier.align(Alignment.End).padding(start = 40.dp), shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
            color = MaterialTheme.colorScheme.primaryContainer) {
            Text(task.request, Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Panel(onClick = { open(task.id) }) {
            StatusLine(task)
            if (active) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                task.steps.takeLast(3).forEach { StepRow(it) }
            } else {
                val answer = task.result.ifBlank { task.error }
                if (answer.isNotBlank()) Text(answer, style = MaterialTheme.typography.bodyMedium)
            }
            if (task.model.isNotBlank()) Note(task.model)
        }
        if (task.mode == Mode.VIRTUAL && (active || task.status == Status.PAUSED)) LiveScreen(app, task)
        if (active) Controls(app, task)
        else if (task.status == Status.PAUSED) Controls(app, task)
    }
}

@Composable
private fun StatusLine(task: Task) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp).background(statusColor(task.status), CircleShape))
    Text(task.status.label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, color = statusColor(task.status))
}

@Composable
private fun StepRow(step: Step) {
    val mark = when { !step.ok -> "!"; step.kind == StepKind.APPROVAL || step.kind == StepKind.QUESTION -> "?"; step.kind == StepKind.PLAN -> "›"; else -> "•" }
    Row {
        Text(mark, Modifier.width(18.dp), color = if (step.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        Note(step.text)
    }
}

/** Approval and question cards, and the pause, resume and stop buttons. */
@Composable
private fun Controls(app: PhoneUseApp, task: Task) {
    val waiting by app.tasks.waiting.collectAsStateWithLifecycle()
    val running by app.tasks.running.collectAsStateWithLifecycle()
    var answer by rememberSaveable(task.id) { mutableStateOf("") }
    when (val w = waiting) {
        is Waiting.Approve -> if (w.request.taskId == task.id) Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Allow this?", style = MaterialTheme.typography.labelLarge)
                Text(w.request.title, style = MaterialTheme.typography.titleMedium)
                if (w.request.detail.isNotBlank()) Text(w.request.detail)
                Note("Needed for: " + w.request.kinds.joinToString { it.label.lowercase() })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ app.tasks.decide(true, task.id) }) { Text("Approve") }
                    OutlinedButton({ app.tasks.decide(false, task.id) }) { Text("Reject") }
                }
            }
        }
        is Waiting.Question -> if (w.taskId == task.id) Panel {
            Text(w.question, style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(answer, { answer = it }, Modifier.fillMaxWidth())
            Button({ app.tasks.reply(answer); answer = "" }, enabled = answer.isNotBlank()) { Text("Answer") }
        }
        null -> {}
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (running == task.id) {
            OutlinedButton({ app.tasks.pause() }) { Text("Pause") }
            OutlinedButton({ app.tasks.stop(task.id) }) { Text("Stop") }
        } else if (task.status == Status.PAUSED) {
            Button({ app.tasks.resume(task.id) }, enabled = running == null) { Text("Continue") }
            OutlinedButton({ app.tasks.stop(task.id) }) { Text("Cancel task") }
        }
    }
}

@Composable
fun History(app: PhoneUseApp, open: (String) -> Unit) {
    val tasks by app.tasks.tasks.collectAsStateWithLifecycle()
    val filters = listOf("All", "Active", "Completed", "Failed", "Cancelled")
    var filter by rememberSaveable { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    val shown = tasks.filter {
        it.request.contains(query, true) && when (filter) {
            "Active" -> !it.status.finished
            "Completed" -> it.status == Status.COMPLETED
            "Failed" -> it.status == Status.FAILED
            "Cancelled" -> it.status == Status.CANCELLED
            else -> true
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search requests") }, singleLine = true)
        Choices(filters, filter, { it }) { filter = it }
        if (shown.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Note("No tasks here yet.") }
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(shown, key = { it.id }) { task ->
                Panel(onClick = { open(task.id) }) {
                    StatusLine(task)
                    Text(task.request, maxLines = 2)
                    Note(whenText(task.created) + " · " + task.mode.label)
                }
            }
        }
    }
}

@Composable
fun TaskDetail(app: PhoneUseApp, id: String, back: () -> Unit, go: (Page) -> Unit) {
    val tasks by app.tasks.tasks.collectAsStateWithLifecycle()
    val task = tasks.firstOrNull { it.id == id } ?: return Body { Note("This task was deleted.") }
    Body {
        Panel {
            StatusLine(task)
            Text(task.request, style = MaterialTheme.typography.titleMedium)
            Note("${whenText(task.created)}\n${task.mode.label}\n${task.model.ifBlank { "No model used" }}")
            Note("${task.rounds} model replies · ${task.tokens} tokens" + if (task.cost > 0) " · about $%.4f".format(task.cost) else "")
            Note("Last saved ${whenText(task.saved)}")
        }
        if (task.mode == Mode.VIRTUAL) LiveScreen(app, task)
        Controls(app, task)
        if (task.result.isNotBlank()) Panel { Text("Result", style = MaterialTheme.typography.titleMedium); Text(task.result) }
        if (task.error.isNotBlank()) Panel { Text("Problem", style = MaterialTheme.typography.titleMedium); Text(task.error, color = MaterialTheme.colorScheme.error) }
        Panel {
            Text("Timeline", style = MaterialTheme.typography.titleMedium)
            task.steps.forEach { StepRow(it) }
        }
        if (task.status.finished) TextButton({ app.tasks.delete(task.id); back() }) { Text("Delete this task") }
    }
}
