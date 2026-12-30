package fr.notes.app

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp

// Un entier par caractère : bits 0-3 = styles, bits 8 et plus = taille.
const val BOLD = 1
const val ITALIC = 2
const val UNDERLINE = 4
const val STRIKE = 8
const val DEFAULT_FORMAT = 16 shl 8

val SIZES = listOf(64, 48, 32, 24, 20, 16, 14, 12)

// Taille des ronds par rapport au texte de la ligne.
private const val MARKER_SCALE = 1.4f

fun sizeOf(code: Int) = code shr 8
fun withSize(code: Int, size: Int) = (code and 0xFF) or (size shl 8)

fun styled(text: String, format: List<Int>): AnnotatedString {
    val builder = AnnotatedString.Builder(text)
    var start = 0
    while (start < text.length) {
        val code = format.getOrElse(start) { DEFAULT_FORMAT }
        var end = start + 1
        while (end < text.length && format.getOrElse(end) { DEFAULT_FORMAT } == code) end++
        val lines = buildList {
            if (code and UNDERLINE != 0) add(TextDecoration.Underline)
            if (code and STRIKE != 0) add(TextDecoration.LineThrough)
        }
        builder.addStyle(
            SpanStyle(
                fontWeight = if (code and BOLD != 0) FontWeight.Bold else null,
                fontStyle = if (code and ITALIC != 0) FontStyle.Italic else null,
                textDecoration = TextDecoration.combine(lines),
                fontSize = sizeOf(code).sp,
            ),
            start, end,
        )
        start = end
    }
    return builder.toAnnotatedString()
}

/** Comme [styled], avec les tâches cochées grisées et barrées. */
fun checklist(text: String, format: List<Int>, doneColor: Color): AnnotatedString {
    val builder = AnnotatedString.Builder(styled(text, format))
    var start = 0
    text.split('\n').forEach { line ->
        if (line.startsWith(TODO) || line.startsWith(DONE)) builder.addStyle(
            SpanStyle(fontSize = (sizeOf(format.getOrElse(start) { DEFAULT_FORMAT }) * MARKER_SCALE).sp),
            start, start + 1,
        )
        if (line.startsWith(DONE)) builder.addStyle(
            SpanStyle(color = doneColor, textDecoration = TextDecoration.LineThrough),
            start + DONE.length, start + line.length,
        )
        start += line.length + 1
    }
    return builder.toAnnotatedString()
}

/** Reporte la mise en forme après une saisie, un collage ou une suppression. */
fun shiftFormat(old: String, new: TextFieldValue, format: List<Int>, typing: Int): List<Int> {
    val text = new.text
    val maxSuffix = minOf(text.length - new.selection.end, old.length).coerceAtLeast(0)
    var suffix = 0
    while (suffix < maxSuffix && old[old.length - 1 - suffix] == text[text.length - 1 - suffix]) suffix++
    val maxPrefix = minOf(old.length, text.length) - suffix
    var prefix = 0
    while (prefix < maxPrefix && old[prefix] == text[prefix]) prefix++
    return format.take(prefix) +
        List(text.length - prefix - suffix) { typing } +
        format.takeLast(suffix)
}
