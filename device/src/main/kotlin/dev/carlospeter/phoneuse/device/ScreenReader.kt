package dev.carlospeter.phoneuse.device

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import dev.carlospeter.phoneuse.core.Element

/** Turns Android's accessibility tree into the short list of elements the model sees. */
internal object ScreenReader {
    private const val MAX_ELEMENTS = 150

    fun read(root: AccessibilityNodeInfo, width: Int, height: Int): List<Element> {
        val out = mutableListOf<Element>()
        walk(root, width, height, out, 0)
        return out
    }

    private fun walk(node: AccessibilityNodeInfo, w: Int, h: Int, out: MutableList<Element>, depth: Int) {
        if (depth > 40 || out.size >= MAX_ELEMENTS) return
        if (!node.isVisibleToUser) return
        val own = own(node)
        val actionable = node.isClickable || node.isEditable || node.isScrollable || node.isCheckable
        if (actionable || own.isNotBlank()) {
            val r = Rect().also(node::getBoundsInScreen)
            fun nx(v: Int) = (v * 1000L / w).toInt().coerceIn(0, 1000)
            fun ny(v: Int) = (v * 1000L / h).toInt().coerceIn(0, 1000)
            if (r.width() > 0 && r.height() > 0) {
                // A button is often an unlabelled box around its text.
                var label = own.ifBlank { if (node.isClickable || node.isCheckable) inner(node, 0).trim() else "" }
                if (node.isCheckable) label = "$label (${if (node.isChecked) "on" else "off"})".trim()
                out += Element(
                    out.size + 1, label.replace('\n', ' ').take(100),
                    node.className?.toString()?.substringAfterLast('.') ?: "View",
                    nx(r.left), ny(r.top), nx(r.right), ny(r.bottom),
                    node.isClickable || node.isCheckable, node.isEditable, node.isScrollable, node.isPassword
                )
            }
        }
        for (i in 0 until node.childCount) walk(node.getChild(i) ?: continue, w, h, out, depth + 1)
    }

    private fun own(node: AccessibilityNodeInfo): String =
        if (node.isPassword) "" else
            (node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription?.takeIf { it.isNotBlank() } ?: node.hintText ?: "").toString()

    private fun inner(node: AccessibilityNodeInfo, depth: Int): String {
        if (depth > 4) return ""
        return buildString {
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                if (child.isClickable) continue
                append(own(child).ifBlank { inner(child, depth + 1) }).append(' ')
                if (length > 100) break
            }
        }
    }
}
