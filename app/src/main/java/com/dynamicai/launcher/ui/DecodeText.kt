package com.dynamicai.launcher.ui

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.delay

private const val GLYPHS = "абвгґдеєжзиіїйклмнопрстуфхцчшщьюяABCDEFGHJKLMNPQRSTUVWXYZ0123456789#%&*+=<>/"

/**
 * Ефект «розшифрування» (за мотивами Halo): текст проявляється зліва направо,
 * а на межі прояву мерехтять випадкові символи. Ще не проявлене — прозоре, тож рядки не стрибають.
 * Довгі тексти розшифровуються не довше [maxMs].
 */
@Composable
fun rememberDecoded(text: String, accent: Color, msPerChar: Int = 12, maxMs: Int = 900, enabled: Boolean = true): AnnotatedString {
    var out by remember(text) { mutableStateOf(if (enabled) AnnotatedString("") else AnnotatedString(text)) }
    LaunchedEffect(text, enabled) {
        if (!enabled || text.isEmpty()) { out = AnnotatedString(text); return@LaunchedEffect }
        val n = text.length
        val dur = (n * msPerChar).coerceIn(260, maxMs)
        val window = 7
        val rnd = java.util.Random(text.hashCode().toLong())
        val start = withFrameMillis { it }
        while (true) {
            val t = withFrameMillis { it } - start
            val k = t.toFloat() / dur
            if (k >= 1f) { out = AnnotatedString(text); break }
            val shown = (k * (n + window)).toInt()
            out = buildAnnotatedString {
                val solid = (shown - window).coerceIn(0, n)
                append(text, 0, solid)
                val edge = shown.coerceIn(0, n)
                if (edge > solid) withStyle(SpanStyle(color = accent)) {
                    for (i in solid until edge) {
                        val c = text[i]
                        append(if (c.isWhitespace()) c else GLYPHS[rnd.nextInt(GLYPHS.length)])
                    }
                }
                if (edge < n) withStyle(SpanStyle(color = Color.Transparent)) { append(text, edge, n) }
            }
            delay(32)   // ~30 к/с вистачає для мерехтіння
        }
    }
    return out
}
