package com.kairotask.app.core.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import com.kairotask.app.core.ui.theme.KairotaskColors

private enum class NoteEntityKind { URL, PHONE, ADDRESS }

private data class DetectedNoteSpan(
    val range: IntRange,
    val text: String,
    val kind: NoteEntityKind
)

private val URL_REGEX = Regex("""(?i)\b((?:https?://|www\.)[^\s<>()]+[^\s<>().,;!?])""")
private val PHONE_REGEX = Regex("""(?<!\d)(?:\+?\d{1,3}[\s.-]?)?(?:\(\d{2,4}\)|\d{2,4})[\s.-]\d{3,4}[\s.-]\d{3,4}(?!\d)""")
private val ADDRESS_REGEX = Regex(
    """\b\d{1,5}\s+[A-Z][A-Za-z0-9'.-]+(?:\s+[A-Z][A-Za-z0-9'.-]+){0,3}\s+(?:St|Street|Ave|Avenue|Blvd|Boulevard|Rd|Road|Dr|Drive|Ln|Lane|Way|Terrace|Ter|Ct|Court|Pl|Place|Pkwy|Parkway)\b\.?"""
)

/**
 * Interactive Rich Notes display with 100% offline automatic linkification for:
 * - URLs (opens external browser)
 * - Phone numbers (launches phone dialer)
 * - Street addresses (opens maps via `geo:0,0?q=...`)
 */
@Composable
fun LinkifiedNotesText(
    notes: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodySmall,
    maxLines: Int = Int.MAX_VALUE
) {
    val context = LocalContext.current
    val baseColor = MaterialTheme.colorScheme.onSurfaceVariant
    val linkColor = KairotaskColors.SoftIndigo

    val annotated = remember(notes, linkColor) {
        val rawMatches = mutableListOf<DetectedNoteSpan>()
        URL_REGEX.findAll(notes).forEach { m ->
            rawMatches += DetectedNoteSpan(m.range, m.value, NoteEntityKind.URL)
        }
        PHONE_REGEX.findAll(notes).forEach { m ->
            rawMatches += DetectedNoteSpan(m.range, m.value, NoteEntityKind.PHONE)
        }
        ADDRESS_REGEX.findAll(notes).forEach { m ->
            rawMatches += DetectedNoteSpan(m.range, m.value, NoteEntityKind.ADDRESS)
        }

        // Deduplicate overlapping ranges preferring earlier/longer spans
        val sorted = rawMatches.sortedWith(compareBy<DetectedNoteSpan> { it.range.first }.thenByDescending { it.range.last })
        val accepted = mutableListOf<DetectedNoteSpan>()
        var lastEnd = -1
        for (span in sorted) {
            if (span.range.first > lastEnd) {
                accepted += span
                lastEnd = span.range.last
            }
        }

        val linkStyles = TextLinkStyles(
            style = SpanStyle(
                color = linkColor,
                textDecoration = TextDecoration.Underline
            )
        )

        buildAnnotatedString {
            var cursor = 0
            for (span in accepted) {
                if (span.range.first > cursor) {
                    append(notes.substring(cursor, span.range.first))
                }
                val start = length
                append(span.text)
                val end = length
                val tag = "${span.kind.name}:${span.text}"
                addLink(
                    clickable = LinkAnnotation.Clickable(
                        tag = tag,
                        styles = linkStyles,
                        linkInteractionListener = {
                            when (span.kind) {
                                NoteEntityKind.URL -> {
                                    val url = if (span.text.startsWith("http", ignoreCase = true)) {
                                        span.text
                                    } else {
                                        "https://${span.text}"
                                    }
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                }
                                NoteEntityKind.PHONE -> {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(span.text)}")))
                                    }
                                }
                                NoteEntityKind.ADDRESS -> {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(span.text)}")))
                                    }
                                }
                            }
                        }
                    ),
                    start = start,
                    end = end
                )
                cursor = span.range.last + 1
            }
            if (cursor < notes.length) {
                append(notes.substring(cursor))
            }
        }
    }

    Text(
        text = annotated,
        style = style.copy(color = baseColor),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}
