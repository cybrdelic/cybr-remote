package com.cybrdelic.antigravity.core.design

import com.cybrdelic.antigravity.core.model.Formatters

/** Pure Kotlin Markdown AST block model (zero Android dependencies — 100% JVM unit testable). */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class BulletList(val items: List<String>) : MarkdownBlock
    data class Checklist(val items: List<Pair<Boolean, String>>) : MarkdownBlock
    data class OrderedList(val items: List<Pair<Int, String>>) : MarkdownBlock
    data class BlockQuote(val text: String) : MarkdownBlock
    data class Alert(val type: String, val text: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data class MediaEmbed(val alt: String, val src: String, val kind: String) : MarkdownBlock // image | video | audio
    data class Carousel(val slides: List<List<MarkdownBlock>>) : MarkdownBlock
    data object HorizontalRule : MarkdownBlock
}

/**
 * Clean, deterministic Markdown block parser supporting:
 * - Fenced code blocks (3+ backticks) & ````carousel blocks (<!-- slide -->)
 * - Standalone & inline media embeds: ![alt](src), [label](video.mp4), [label](audio.mp3)
 * - GitHub Alerts (> [!NOTE] / [!TIP] / [!IMPORTANT] / [!WARNING] / [!CAUTION])
 * - Checklists (- [x] / - [ ]), ordered/unordered lists, GFM pipe tables, headings, HRs
 */
object MarkdownParser {
    private val HEADING_RE = Regex("^(#{1,6})\\s+(.+)$")
    private val CHECKLIST_RE = Regex("^\\s*[-*+]\\s+\\[([ xX])]\\s+(.+)$")
    private val BULLET_RE = Regex("^\\s*[-*+]\\s+(.+)$")
    private val ORDERED_RE = Regex("^\\s*(\\d+)\\.\\s+(.+)$")
    private val HR_RE = Regex("^\\s*(?:---+|\\*\\*\\*+|___+)\\s*$")
    private val TABLE_SEP_RE = Regex("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)*\\|?\\s*$")
    private val MEDIA_LINK_RE = Regex("(!?)\\[([^\\]]*)]\\(((?:[^()]|\\([^()]*\\))+)\\)")
    private val ALERT_TAG_RE = Regex("^\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)](?:\\s+(.*))?$", RegexOption.IGNORE_CASE)

    fun parse(markdown: String): List<MarkdownBlock> {
        if (markdown.isBlank()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").split('\n')
        val out = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Carousel block: ````carousel ... <!-- slide --> ... ````
            if (trimmed.startsWith("````") && trimmed.lowercase().contains("carousel")) {
                val buf = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("````")) {
                    if (buf.isNotEmpty()) buf.append('\n')
                    buf.append(lines[i])
                    i++
                }
                if (i < lines.size) i++
                val slides = buf.toString()
                    .split(Regex("<!--\\s*slide\\s*-->", RegexOption.IGNORE_CASE))
                    .map { parse(it.trim()) }
                    .filter { it.isNotEmpty() }
                if (slides.isNotEmpty()) out += MarkdownBlock.Carousel(slides)
                continue
            }

            // Fenced code block (3 or more backticks)
            if (trimmed.startsWith("```")) {
                val fenceLen = trimmed.takeWhile { it == '`' }.length
                val lang = trimmed.substring(fenceLen).trim()
                val buf = StringBuilder()
                i++
                while (i < lines.size) {
                    val lt = lines[i].trim()
                    if (lt.length >= fenceLen && lt.all { it == '`' }) {
                        i++
                        break
                    }
                    if (buf.isNotEmpty()) buf.append('\n')
                    buf.append(lines[i])
                    i++
                }
                out += MarkdownBlock.CodeBlock(lang, buf.toString())
                continue
            }

            // Horizontal rule
            if (HR_RE.matches(trimmed)) {
                out += MarkdownBlock.HorizontalRule
                i++
                continue
            }

            // Heading
            val headingMatch = HEADING_RE.matchEntire(trimmed)
            if (headingMatch != null) {
                out += MarkdownBlock.Heading(headingMatch.groupValues[1].length, headingMatch.groupValues[2].trim())
                i++
                continue
            }

            // GFM Table
            if (trimmed.contains('|') && i + 1 < lines.size && TABLE_SEP_RE.matches(lines[i + 1])) {
                val headers = splitPipeRow(trimmed)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
                    rows += splitPipeRow(lines[i])
                    i++
                }
                out += MarkdownBlock.Table(headers, rows)
                continue
            }

            // Standalone or inline media embeds: ![alt](src), [label](video.mp4), [label](audio.mp3)
            if (containsMediaEmbed(line)) {
                emitLineWithMediaEmbeds(line, out)
                i++
                continue
            }

            // Blockquote or GitHub Alert (> [!NOTE] / [!TIP] / [!IMPORTANT] / [!WARNING] / [!CAUTION])
            if (trimmed.startsWith(">")) {
                val buf = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    buf += lines[i].trim().removePrefix(">").trim()
                    i++
                }
                val firstLine = buf.firstOrNull().orEmpty()
                val alertMatch = ALERT_TAG_RE.matchEntire(firstLine)
                if (alertMatch != null) {
                    val type = alertMatch.groupValues[1].uppercase()
                    val firstRest = alertMatch.groupValues[2].trim()
                    val body = buildList {
                        if (firstRest.isNotEmpty()) add(firstRest)
                        addAll(buf.drop(1))
                    }.joinToString("\n").trim()
                    out += MarkdownBlock.Alert(type, body)
                } else {
                    out += MarkdownBlock.BlockQuote(buf.joinToString("\n"))
                }
                continue
            }

            // Checklist (- [x] / - [ ])
            if (CHECKLIST_RE.matches(line)) {
                val items = mutableListOf<Pair<Boolean, String>>()
                while (i < lines.size) {
                    val m = CHECKLIST_RE.matchEntire(lines[i]) ?: break
                    items += (m.groupValues[1].equals("x", ignoreCase = true)) to m.groupValues[2].trim()
                    i++
                }
                out += MarkdownBlock.Checklist(items)
                continue
            }

            // Unordered list
            if (BULLET_RE.matches(line)) {
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    if (CHECKLIST_RE.matches(lines[i])) break
                    val m = BULLET_RE.matchEntire(lines[i]) ?: break
                    items += m.groupValues[1].trim()
                    i++
                }
                out += MarkdownBlock.BulletList(items)
                continue
            }

            // Ordered list
            if (ORDERED_RE.matches(line)) {
                val items = mutableListOf<Pair<Int, String>>()
                while (i < lines.size) {
                    val m = ORDERED_RE.matchEntire(lines[i]) ?: break
                    items += (m.groupValues[1].toIntOrNull() ?: (items.size + 1)) to m.groupValues[2].trim()
                    i++
                }
                out += MarkdownBlock.OrderedList(items)
                continue
            }

            // Paragraph (coalesce contiguous plain lines)
            val para = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i]
                val t = cur.trim()
                if (t.isEmpty() || t.startsWith("```") || t.startsWith(">") ||
                    HEADING_RE.matches(t) || CHECKLIST_RE.matches(cur) || BULLET_RE.matches(cur) ||
                    ORDERED_RE.matches(cur) || HR_RE.matches(t) || containsMediaEmbed(cur)
                ) break
                para += t
                i++
            }
            if (para.isNotEmpty()) out += MarkdownBlock.Paragraph(para.joinToString(" "))
        }
        return out
    }

    private fun containsMediaEmbed(line: String): Boolean {
        for (m in MEDIA_LINK_RE.findAll(line)) {
            if (isInsideInlineCode(line, m.range.first)) continue
            val isBang = m.groupValues[1] == "!"
            val src = m.groupValues[3].trim()
            if (isBang || Formatters.looksLikeVideo(src) || Formatters.looksLikeAudio(src)) return true
        }
        return false
    }

    private fun emitLineWithMediaEmbeds(line: String, out: MutableList<MarkdownBlock>) {
        var cursor = 0
        for (m in MEDIA_LINK_RE.findAll(line)) {
            if (isInsideInlineCode(line, m.range.first)) continue
            val isBang = m.groupValues[1] == "!"
            val alt = m.groupValues[2].trim()
            val src = m.groupValues[3].trim()
            val kind = when {
                Formatters.looksLikeVideo(src) -> "video"
                Formatters.looksLikeAudio(src) -> "audio"
                isBang -> "image"
                else -> continue
            }
            val before = line.substring(cursor, m.range.first).trim()
            if (before.isNotEmpty()) out += MarkdownBlock.Paragraph(before)
            out += MarkdownBlock.MediaEmbed(alt = alt, src = src, kind = kind)
            cursor = m.range.last + 1
        }
        val after = line.substring(cursor).trim()
        if (after.isNotEmpty()) out += MarkdownBlock.Paragraph(after)
    }

    private fun isInsideInlineCode(line: String, index: Int): Boolean {
        var ticks = 0
        for (k in 0 until index.coerceAtMost(line.length)) {
            if (line[k] == '`') ticks++
        }
        return ticks % 2 == 1
    }

    private fun splitPipeRow(line: String): List<String> =
        line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }
}
