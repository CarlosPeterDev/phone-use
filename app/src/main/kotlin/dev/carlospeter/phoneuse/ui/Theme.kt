package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal val Good = Color(0xFF6FE0B0)
internal val Warn = Color(0xFFFFC46B)
internal val Muted = Color(0xFFA5A9C6)

@Composable
internal fun PhoneUseTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Color(0xFF8C9BFF), onPrimary = Color(0xFF0B0D17), background = Color(0xFF0B0D17), surface = Color(0xFF0B0D17),
        surfaceContainer = Color(0xFF121527), surfaceVariant = Color(0xFF171B30), onBackground = Color(0xFFE9EAF7),
        onSurface = Color(0xFFE9EAF7), onSurfaceVariant = Muted, secondaryContainer = Color(0xFF2A3160), error = Color(0xFFFF8A95)
    ),
    content = content
)

/** A scrolling screen with a title; centred and narrow on tablets. */
@Composable
internal fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 18.dp)) {
            item {
                Column(Modifier.padding(vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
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
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
internal fun Note(text: String, color: Color = Muted) = Text(text, color = color, style = MaterialTheme.typography.bodyMedium)

@Composable
internal fun Primary(label: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled) { Text(label) }

@Composable
internal fun Secondary(label: String, onClick: () -> Unit) =
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(label) }
