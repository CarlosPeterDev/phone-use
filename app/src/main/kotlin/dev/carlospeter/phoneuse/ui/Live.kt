package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.PhoneUseApp
import dev.carlospeter.phoneuse.core.*
import kotlinx.coroutines.launch

/**
 * The private virtual display, live inside the chat. While the task works it is view only; pause it and you can tap, swipe,
 * type and press Back on it yourself, then Continue and the agent picks up from the new screen.
 */
@Composable
fun LiveScreen(app: PhoneUseApp, task: Task) {
    val frame by app.tasks.virtual.frames.collectAsStateWithLifecycle()
    val running by app.tasks.running.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val mine = running == task.id
    val paused = task.status == Status.PAUSED && !mine
    Panel {
        Text("Virtual display", style = MaterialTheme.typography.titleMedium)
        val shown = frame
        if (shown == null) Note("Nothing is on the display yet. It appears when the task opens an app.")
        else {
            Image(shown.asImageBitmap(), "Virtual display", Modifier.fillMaxWidth().heightIn(max = 420.dp)
                .aspectRatio(shown.width.toFloat() / shown.height)
                .then(if (!paused) Modifier else Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var last: Offset = down.position
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            last = change.position
                            change.consume()
                            if (!change.pressed) break
                        }
                        fun x(o: Offset) = (o.x * 1000 / size.width).toInt().coerceIn(0, 1000)
                        fun y(o: Offset) = (o.y * 1000 / size.height).toInt().coerceIn(0, 1000)
                        val end = last
                        scope.launch { message = runCatching { app.tasks.virtual.userGesture(x(down.position), y(down.position), x(end), y(end)) }.exceptionOrNull()?.message ?: "" }
                    }
                }))
        }
        if (mine) {
            Note("Watching live. Pause to take over for a moment.")
            OutlinedButton({ app.tasks.pause() }) { Text("Pause and take over") }
        } else if (paused) {
            Note("You are in control. Tap or swipe the display, type below, then press Continue.")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("Type into the selected field") }, singleLine = true)
                Button({ scope.launch { message = runCatching { app.tasks.virtual.typeText(null, text) }.exceptionOrNull()?.message ?: ""; text = "" } }, enabled = text.isNotBlank()) { Text("Type") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ scope.launch { runCatching { app.tasks.virtual.key(Key.BACK) } } }) { Text("Back") }
                OutlinedButton({ scope.launch { runCatching { app.tasks.virtual.key(Key.HOME) } } }) { Text("Home") }
                Button({ app.tasks.resume(task.id) }, enabled = running == null) { Text("Continue") }
            }
        }
        if (message.isNotBlank()) Note(message)
    }
}
