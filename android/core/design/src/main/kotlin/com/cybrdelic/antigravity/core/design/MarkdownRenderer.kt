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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.cybrdelic.antigravity.core.model.Formatters
import com.cybrdelic.antigravity.core.model.MediaItem

/**
 * Rich, zero-slop Compose Markdown renderer backed by [MarkdownParser] & [SyntaxHighlighter].
 * Renders inline images, video cards, audio cards, swipeable carousels, GitHub alert callouts,
 * checklists, GFM pipe tables, and syntax-highlighted code/diff wells — with zero inline prose tag clutter.
 */
@Composable
fun CybrMarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    convId: String = "",
    resolveUrl: (String) -> String = { it },
    onLinkClick: (String) -> Unit = {},
    onMediaClick: (MediaItem) -> Unit = {},
) {
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }
    SelectionContainer {
        MarkdownBlockList(
            blocks = blocks,
            modifier = modifier,
            convId = convId,
            resolveUrl = resolveUrl,
            onLinkClick = onLinkClick,
            onMediaClick = onMediaClick,
        )
    }
}

@Composable
private fun MarkdownBlockList(
    blocks: List<MarkdownBlock>,
    modifier: Modifier = Modifier,
    convId: String,
    resolveUrl: (String) -> String,
    onLinkClick: (String) -> Unit,
    onMediaClick: (MediaItem) -> Unit,
) {
    val palette = LocalCybrPalette.current
    val clipboard = LocalClipboardManager.current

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

                is MarkdownBlock.MediaEmbed -> {
                    InlineMediaCard(
                        embed = block,
                        convId = convId,
                        resolveUrl = resolveUrl,
                        onMediaClick = onMediaClick,
                    )
                }

                is MarkdownBlock.Carousel -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        block.slides.forEach { slideBlocks ->
                            CybrSurfaceCard(
                                modifier = Modifier.width(290.dp),
                                contentPadding = PaddingValues(10.dp),
                            ) {
                                MarkdownBlockList(
                                    blocks = slideBlocks,
                                    convId = convId,
                                    resolveUrl = resolveUrl,
                                    onLinkClick = onLinkClick,
                                    onMediaClick = onMediaClick,
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    var copied by remember(block.code) { mutableStateOf(false) }
                    val highlighted = remember(block.code, block.language, palette) {
                        SyntaxHighlighter.highlight(block.code, block.language, palette)
                    }
                    CybrCodeWell(contentPadding = PaddingValues(0.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.ink.copy(alpha = if (palette.lightMode) 0.04f else 0.05f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = block.language.ifBlank { "CODE" }.uppercase(),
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
                                text = highlighted,
                                color = palette.ink,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }

                is MarkdownBlock.Checklist -> {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        block.items.forEach { (checked, item) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                            ) {
                                CybrIcon(
                                    name = if (checked) "check_circle" else "circle_outline",
                                    tint = if (checked) palette.green else palette.faint,
                                    size = 15.dp,
                                    modifier = Modifier.padding(top = 3.dp, end = 8.dp),
                                )
                                InlineFormattedText(
                                    raw = item,
                                    baseStyle = TextStyle(
                                        color = if (checked) palette.muted else palette.ink,
                                        fontSize = 14.sp,
                                        lineHeight = 21.sp,
                                    ),
                                    onLinkClick = onLinkClick,
                                    modifier = Modifier.weight(1f),
                                )
                            }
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

                is MarkdownBlock.Alert -> {
                    val (accent, bg, icon, label) = when (block.type.uppercase()) {
                        "TIP" -> Quad(palette.green, palette.greenBg, "check_circle", "Tip")
                        "IMPORTANT" -> Quad(palette.accentText, palette.accentSubtle, "info", "Important")
                        "WARNING" -> Quad(palette.amber, palette.amberBg, "warning", "Warning")
                        "CAUTION" -> Quad(palette.red, palette.redBg, "warning", "Caution")
                        else -> Quad(palette.accentText, palette.accentSubtle, "info", "Note")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CybrShapes.Surface)
                            .background(bg)
                            .padding(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(36.dp)
                                .clip(CybrShapes.Capsule)
                                .background(accent),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CybrIcon(icon, tint = accent, size = 14.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(label, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (block.text.isNotBlank()) {
                                InlineFormattedText(
                                    raw = block.text,
                                    baseStyle = TextStyle(color = palette.ink, fontSize = 13.5.sp, lineHeight = 20.sp),
                                    onLinkClick = onLinkClick,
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

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun InlineMediaCard(
    embed: MarkdownBlock.MediaEmbed,
    convId: String,
    resolveUrl: (String) -> String,
    onMediaClick: (MediaItem) -> Unit,
) {
    val p = LocalCybrPalette.current
    val title = embed.alt.ifBlank { Formatters.basename(embed.src) }
    val relMediaUrl = remember(convId, embed.src) { Formatters.resolveMediaUrl(convId, embed.src) }
    val relThumbUrl = remember(convId, embed.src, embed.kind) {
        if (embed.kind == "video") Formatters.resolveVideoThumbUrl(convId, embed.src) else relMediaUrl
    }
    val absThumbUrl = resolveUrl(relThumbUrl)
    val mediaItem = remember(embed, relMediaUrl, relThumbUrl, title) {
        MediaItem(
            name = title,
            path = Formatters.stripFileScheme(embed.src),
            mediaKind = embed.kind,
            urlPath = relMediaUrl,
            thumbUrlPath = relThumbUrl,
            caption = embed.alt,
        )
    }

    when (embed.kind) {
        "audio" -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .cybrSurface(p.surface, p.hairline, CybrShapes.Surface)
                    .clickable { onMediaClick(mediaItem) }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CybrShapes.Capsule)
                        .background(p.accentSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    CybrIcon("play", tint = p.accentText, size = 15.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = p.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("Audio · Tap to play", color = p.faint, fontSize = 11.5.sp)
                }
                CybrIcon("audio", tint = p.muted, size = 16.dp)
            }
        }

        "video" -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cybrSurface(p.surfaceAlt, p.hairline, CybrShapes.Surface)
                    .clickable { onMediaClick(mediaItem) },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(CybrShapes.Surface)
                        .background(Color(0xFF0A0C10)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (absThumbUrl.isNotEmpty()) {
                        AsyncImage(
                            model = absThumbUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CybrShapes.Capsule)
                            .background(Color.Black.copy(alpha = 0.62f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CybrIcon("play", tint = Color.White, size = 20.dp)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        color = p.ink,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text("Video", color = p.faint, fontSize = 11.sp)
                }
            }
        }

        else -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cybrSurface(p.surfaceAlt, p.hairline, CybrShapes.Surface)
                    .clickable { onMediaClick(mediaItem) },
            ) {
                AsyncImage(
                    model = absThumbUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 280.dp)
                        .clip(CybrShapes.Surface),
                )
                if (embed.alt.isNotBlank()) {
                    Text(
                        text = embed.alt,
                        color = p.muted,
                        fontSize = 11.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

private val INLINE_TOKEN_RE = Regex(
    "(\\[([^\\]]+)\\]\\(([^)]+)\\)|`([^`]+)`|\\*\\*([^*]+)\\*\\*|\\*([^*]+)\\*|~~([^~]+)~~)",
)

@Composable
private fun InlineFormattedText(
    raw: String,
    baseStyle: TextStyle,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCybrPalette.current
    val annotated = remember(raw, palette, onLinkClick) {
        buildAnnotatedString {
            var cursor = 0
            for (m in INLINE_TOKEN_RE.findAll(raw)) {
                if (m.range.first > cursor) append(raw.substring(cursor, m.range.first))
                when {
                    m.groups[2] != null && m.groups[3] != null -> {
                        val label = m.groupValues[2]
                        val target = m.groupValues[3]
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = "URL",
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = palette.accentText,
                                        textDecoration = TextDecoration.Underline,
                                    ),
                                ),
                                linkInteractionListener = { onLinkClick(target) },
                            ),
                        ) {
                            append(label)
                        }
                    }
                    m.groups[4] != null -> {
                        val code = m.groupValues[4]
                        val start = length
                        append(" $code ")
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

    Text(
        text = annotated,
        style = baseStyle,
        modifier = modifier,
    )
}
