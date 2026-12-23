package com.cybrdelic.antigravity.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Clean, zero-slop Compose Markdown renderer backed by [MarkdownParser].
 * No inline colored prose tags (`PY`/`JS`), uniform `CybrCodeWell` code blocks,
 * and clickable URL / file links.
 */
@Composable
fun CybrMarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    onLinkClick: (String) -> Unit = {},
) {
    val palette = LocalCybrPalette.current
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }
    val clipboard = LocalClipboardManager.current

    SelectionContainer {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            blocks.forEach { block ->
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val size = when (block.level) {
                            1 -> 18.sp
                            2 -> 16.sp
                            3 -> 14.5.sp
                            else -> 13.5.sp
                        }
                        InlineFormattedText(
                            raw = block.text,
                            baseStyle = TextStyle(
                                color = palette.ink,
                                fontSize = size,
                                fontWeight = FontWeight.Bold,
                                lineHeight = size * 1.32f,
                            ),
                            onLinkClick = onLinkClick,
                        )
                    }
                    is MarkdownBlock.Paragraph -> {
                        InlineFormattedText(
                            raw = block.text,
                            baseStyle = TextStyle(
                                color = palette.ink,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                            ),
                            onLinkClick = onLinkClick,
                        )
                    }
                    is MarkdownBlock.CodeBlock -> {
                        var copied by remember(block.code) { mutableStateOf(false) }
                        CybrCodeWell(contentPadding = PaddingValues(0.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(palette.ink.copy(alpha = if (palette.lightMode) 0.04f else 0.05f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = block.language.uppercase(),
                                    color = palette.faint,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = if (copied) "Copied" else "Copy",
                                    color = if (copied) palette.green else palette.muted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(CybrShapes.Capsule)
                                        .clickable {
                                            clipboard.setText(AnnotatedString(block.code))
                                            copied = true
                                        }
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                            CybrHairline()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp),
                            ) {
                                Text(
                                    text = block.code,
                                    color = palette.ink,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 18.sp,
                                )
                            }
                        }
                    }
                    is MarkdownBlock.BulletList -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            block.items.forEach { item ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "\u2022",
                                        color = palette.faint,
                                        fontSize = 14.sp,
                                        modifier = Modifier.padding(end = 8.dp),
                                    )
                                    InlineFormattedText(
                                        raw = item,
                                        baseStyle = TextStyle(color = palette.ink, fontSize = 14.sp, lineHeight = 21.sp),
                                        onLinkClick = onLinkClick,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                    is MarkdownBlock.OrderedList -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            block.items.forEach { (num, item) ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "$num.",
                                        color = palette.faint,
                                        fontSize = 13.5.sp,
                                        modifier = Modifier.padding(end = 8.dp),
                                    )
                                    InlineFormattedText(
                                        raw = item,
                                        baseStyle = TextStyle(color = palette.ink, fontSize = 14.sp, lineHeight = 21.sp),
                                        onLinkClick = onLinkClick,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                    is MarkdownBlock.BlockQuote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .height(22.dp)
                                    .clip(CybrShapes.Capsule)
                                    .background(palette.border),
                            )
                            Spacer(Modifier.width(10.dp))
                            InlineFormattedText(
                                raw = block.text,
                                baseStyle = TextStyle(color = palette.muted, fontSize = 13.5.sp, lineHeight = 20.sp),
                                onLinkClick = onLinkClick,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    is MarkdownBlock.Table -> {
                        CybrCodeWell(contentPadding = PaddingValues(10.dp)) {
                            Column(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    block.headers.forEach { h ->
                                        Text(
                                            text = h,
                                            color = palette.ink,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                CybrHairline()
                                block.rows.forEach { r ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        r.forEach { cell ->
                                            Text(text = cell, color = palette.muted, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    MarkdownBlock.HorizontalRule -> CybrHairline()
                }
            }
        }
    }
}

private val INLINE_TOKEN_RE = Regex(
    "(\\[([^\\]]+)\\]\\(([^)]+)\\)|`([^`]+)`|\\*\\*([^*]+)\\*\\*|\\*([^*]+)\\*|~~([^~]+)~~)",
)

@Suppress("DEPRECATION")
@Composable
private fun InlineFormattedText(
    raw: String,
    baseStyle: TextStyle,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCybrPalette.current
    val annotated = remember(raw, palette) {
        buildAnnotatedString {
            var cursor = 0
            for (m in INLINE_TOKEN_RE.findAll(raw)) {
                if (m.range.first > cursor) append(raw.substring(cursor, m.range.first))
                when {
                    m.groups[2] != null && m.groups[3] != null -> {
                        val label = m.groupValues[2]
                        val target = m.groupValues[3]
                        val start = length
                        append(label)
                        addStyle(
                            SpanStyle(
                                color = palette.accentText,
                                textDecoration = TextDecoration.Underline,
                            ),
                            start,
                            length,
                        )
                        addStringAnnotation("URL", target, start, length)
                    }
                    m.groups[4] != null -> {
                        val code = m.groupValues[4]
                        val start = length
                        append(code)
                        addStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                background = palette.surfaceAlt,
                                color = palette.ink,
                            ),
                            start,
                            length,
                        )
                    }
                    m.groups[5] != null -> {
                        val start = length
                        append(m.groupValues[5])
                        addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, length)
                    }
                    m.groups[6] != null -> {
                        val start = length
                        append(m.groupValues[6])
                        addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                    }
                    m.groups[7] != null -> {
                        val start = length
                        append(m.groupValues[7])
                        addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, length)
                    }
                }
                cursor = m.range.last + 1
            }
            if (cursor < raw.length) append(raw.substring(cursor))
        }
    }

    ClickableText(
        text = annotated,
        style = baseStyle,
        modifier = modifier,
        onClick = { offset ->
            annotated.getStringAnnotations("URL", offset, offset)
                .firstOrNull()
                ?.let { onLinkClick(it.item) }
        },
    )
}
