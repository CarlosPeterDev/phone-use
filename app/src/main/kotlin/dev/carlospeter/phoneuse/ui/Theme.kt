package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.carlospeter.phoneuse.Ui
import dev.carlospeter.phoneuse.tr

private val LocalDark = staticCompositionLocalOf { true }

internal val Good: Color @Composable get() = if (LocalDark.current) Color(0xFF6FE0B0) else Color(0xFF0F7A54)
internal val Warn: Color @Composable get() = if (LocalDark.current) Color(0xFFFFC46B) else Color(0xFF8F5B00)
internal val Muted: Color @Composable get() = if (LocalDark.current) Color(0xFFA5A9C6) else Color(0xFF53587A)

private val dark = darkColorScheme(
    primary = Color(0xFF8C9BFF), onPrimary = Color(0xFF0B0D17), background = Color(0xFF0B0D17), surface = Color(0xFF0B0D17),
    surfaceContainer = Color(0xFF121527), surfaceVariant = Color(0xFF171B30), onBackground = Color(0xFFE9EAF7),
    onSurface = Color(0xFFE9EAF7), onSurfaceVariant = Color(0xFFA5A9C6), secondaryContainer = Color(0xFF2A3160), error = Color(0xFFFF8A95)
)

private val light = lightColorScheme(
    primary = Color(0xFF3D4DC4), onPrimary = Color.White, background = Color(0xFFF6F6FC), surface = Color(0xFFF6F6FC),
    surfaceContainer = Color(0xFFECEDF8), surfaceVariant = Color.White, onBackground = Color(0xFF171A2E),
    onSurface = Color(0xFF171A2E), onSurfaceVariant = Color(0xFF53587A), secondaryContainer = Color(0xFFDDE1FF), error = Color(0xFFB3261E)
)

@Composable
fun darkNow() = when (Ui.theme) {
    "dark" -> true
    "light" -> false
    else -> isSystemInDarkTheme()
}

@Composable
internal fun PhoneUseTheme(content: @Composable () -> Unit) {
    val night = darkNow()
    CompositionLocalProvider(
        LocalDark provides night,
        LocalLayoutDirection provides if (Ui.arabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        MaterialTheme(colorScheme = if (night) dark else light) {
            Surface(Modifier.fillMaxSize(), content = content)
        }
    }
}

/** A scrolling screen with a title; centred and narrow on tablets. */
@Composable
internal fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 18.dp)) {
            item {
                Column(Modifier.padding(vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(tr(title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    content()
                }
            }
        }
    }
}

@Composable
internal fun Panel(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(tr(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
internal fun Note(text: String, color: Color = Muted) = Text(tr(text), color = color, style = MaterialTheme.typography.bodyMedium)

@Composable
internal fun Primary(label: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled) { Text(tr(label)) }

@Composable
internal fun Secondary(label: String, onClick: () -> Unit) =
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr(label)) }

/** Two or three related actions sharing one line. */
@Composable
internal fun Buttons(vararg actions: Pair<String, () -> Unit>) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { (label, action) ->
            OutlinedButton(action, Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp)) { Text(tr(label)) }
        }
    }

@Composable
internal fun Toggle(title: String, detail: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(tr(title))
            Note(detail)
        }
        Switch(on, set)
    }
}

/** One of a few values. */
@Composable
internal fun Choice(options: List<Pair<String, String>>, current: String, set: (String) -> Unit) =
    Column {
        options.forEach { (value, label) ->
            Row(Modifier.fillMaxWidth().clickable { set(value) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(current == value, { set(value) })
                Text(tr(label), Modifier.padding(start = 8.dp))
            }
        }
    }

/** A line that opens another screen. */
@Composable
internal fun Link(title: String, detail: String, warn: Boolean = false, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(tr(title))
            Note(detail, if (warn) Warn else Muted)
        }
        Text(if (Ui.arabic) "‹" else "›", color = Muted, style = MaterialTheme.typography.titleLarge)
    }
}
