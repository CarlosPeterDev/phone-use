package dev.carlospeter.phoneuse.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.carlospeter.phoneuse.core.Markdown
import dev.carlospeter.phoneuse.core.Markdown.Block
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** A release description, drawn from the Markdown GitHub returned. */
@Composable
internal fun MarkdownText(text: String) {
    val blocks = remember(text) { Markdown.parse(text) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { Draw(it) }
    }
}

@Composable
private fun rich(spans: List<Markdown.Span>): AnnotatedString {
    val link = MaterialTheme.colorScheme.primary
    val code = MaterialTheme.colorScheme.secondaryContainer
    return buildAnnotatedString {
        spans.forEach { s ->
            val style = SpanStyle(
                fontWeight = if (s.bold) FontWeight.Bold else null,
                fontStyle = if (s.italic) FontStyle.Italic else null,
                fontFamily = if (s.code) FontFamily.Monospace else null,
                background = if (s.code) code else Color.Unspecified,
                textDecoration = if (s.strike) TextDecoration.LineThrough else null
            )
            val target = s.link
            if (target != null) {
                withLink(LinkAnnotation.Url(target, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) {
                    withStyle(style) { append(s.text) }
                }
            } else withStyle(style) { append(s.text) }
        }
    }
}

@Composable
private fun Draw(block: Block) {
    val type = MaterialTheme.typography
    when (block) {
        is Block.Heading -> Text(rich(block.spans), style = when (block.level) {
            1 -> type.titleLarge; 2 -> type.titleMedium; else -> type.titleSmall
        }, fontWeight = FontWeight.Bold)
        is Block.Paragraph -> Text(rich(block.spans), style = type.bodyMedium)
        is Block.Item -> Row(Modifier.padding(start = (block.depth * 18).dp)) {
            Text(block.number?.let { "$it." } ?: "•", Modifier.widthIn(min = 20.dp).padding(end = 6.dp), style = type.bodyMedium)
            Text(rich(block.spans), style = type.bodyMedium)
        }
        is Block.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            Text(rich(block.spans), Modifier.padding(start = 10.dp), color = Muted, style = type.bodyMedium)
        }
        is Block.Code -> Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.background)) {
            Text(block.text, Modifier.horizontalScroll(rememberScrollState()).padding(12.dp),
                fontFamily = FontFamily.Monospace, style = type.bodySmall, softWrap = false)
        }
        is Block.Image -> RemoteImage(block.url, block.alt)
        Block.Rule -> HorizontalDivider()
    }
}

private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}

/** Fetches a picture over HTTPS and shrinks it to at most 1600 pixels a side. */
private fun fetch(url: String): Bitmap? = runCatching {
    cache.get(url)?.let { return it }
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 15_000
    c.readTimeout = 30_000
    val bytes = try {
        if (c.responseCode != 200 || c.contentLengthLong > 15_000_000) return null
        c.inputStream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > 15_000_000) return null
            }
            out.toByteArray()
        }
    } finally {
        c.disconnect()
    }
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
    var sample = 1
    while (maxOf(size.outWidth, size.outHeight) / sample > 1600) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?.also { cache.put(url, it) }
}.getOrNull()

@Composable
private fun RemoteImage(url: String, alt: String) {
    var failed by remember(url) { mutableStateOf(false) }
    var larger by remember(url) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(cache.get(url), url) {
        if (value == null) value = withContext(Dispatchers.IO) { fetch(url) }
        failed = value == null
    }
    val shown = bitmap
    if (shown == null) {
        Note(if (failed) "Picture not available${if (alt.isBlank()) "" else ": $alt"}" else "Loading picture…")
        return
    }
    Image(shown.asImageBitmap(), alt.ifBlank { "Picture in the release notes" },
        Modifier.fillMaxWidth().aspectRatio(shown.width.toFloat() / shown.height).clip(RoundedCornerShape(12.dp)).clickable { larger = true },
        contentScale = ContentScale.Fit)
    if (larger) Dialog({ larger = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var x by remember { mutableFloatStateOf(0f) }
        var y by remember { mutableFloatStateOf(0f) }
        Box(Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { larger = false } }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    x = if (scale == 1f) 0f else x + pan.x
                    y = if (scale == 1f) 0f else y + pan.y
                }
            }) {
            Image(shown.asImageBitmap(), alt.ifBlank { "Picture" },
                Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = x, translationY = y),
                contentScale = ContentScale.Fit)
        }
    }
}
