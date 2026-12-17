package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.carlospeter.phoneuse.core.Status

private val dark = darkColorScheme(
    primary = Color(0xFFA99BFF), onPrimary = Color(0xFF1C1250), primaryContainer = Color(0xFF3B2F8F), onPrimaryContainer = Color(0xFFE6E0FF),
    secondary = Color(0xFF4FE0C0), onSecondary = Color(0xFF00382D), secondaryContainer = Color(0xFF1F3F45), onSecondaryContainer = Color(0xFFC3FFF0),
    background = Color(0xFF0E1020), onBackground = Color(0xFFE7E7F3), surface = Color(0xFF0E1020), onSurface = Color(0xFFE7E7F3),
    surfaceVariant = Color(0xFF23264A), onSurfaceVariant = Color(0xFFB9BAD6), surfaceContainer = Color(0xFF171A30),
    surfaceContainerHighest = Color(0xFF232743), surfaceContainerHigh = Color(0xFF1D2039), surfaceContainerLow = Color(0xFF141729),
    outline = Color(0xFF6C6F94), outlineVariant = Color(0xFF34375A), error = Color(0xFFFF8A94)
)

private val light = lightColorScheme(
    primary = Color(0xFF5646C9), onPrimary = Color.White, primaryContainer = Color(0xFFE6E0FF), onPrimaryContainer = Color(0xFF1C1250),
    secondary = Color(0xFF006B57), onSecondary = Color.White, secondaryContainer = Color(0xFFCDF5EA), onSecondaryContainer = Color(0xFF00201A),
    background = Color(0xFFF8F7FF), onBackground = Color(0xFF17182B), surface = Color(0xFFF8F7FF), onSurface = Color(0xFF17182B),
    surfaceVariant = Color(0xFFE5E3F2), onSurfaceVariant = Color(0xFF494A66), surfaceContainer = Color(0xFFEFEDFB),
    surfaceContainerHighest = Color(0xFFE5E3F4), surfaceContainerHigh = Color(0xFFEAE8F8), surfaceContainerLow = Color(0xFFF3F2FD),
    outline = Color(0xFF787999), outlineVariant = Color(0xFFCBC9DE), error = Color(0xFFB3261E)
)

private val type = Typography().let {
    it.copy(
        headlineMedium = it.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        titleLarge = it.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = it.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp)
    )
}

@Composable
fun PhoneUseTheme(isDark: Boolean, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isDark) dark else light, typography = type, content = content)

@Composable
fun statusColor(status: Status): Color = when (status) {
    Status.COMPLETED -> MaterialTheme.colorScheme.secondary
    Status.FAILED, Status.CANCELLED -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.primary
}

/** A scrolling screen body with the usual spacing. */
@Composable
fun Body(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)

@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column((if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail.isNotEmpty()) Note(detail)
        }
        Switch(checked, onChange)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun <T> Choices(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(label(it)) }) }
    }
}
