package com.cybrdelic.antigravity.core.design

/** Pure Kotlin Markdown AST block model (zero Android dependencies — 100% JVM unit testable). */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class BulletList(val items: List<String>) : MarkdownBlock
    data class OrderedList(val items: List<Pair<Int, String>>) : MarkdownBlock
    data class BlockQuote(val text: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object HorizontalRule : MarkdownBlock
}

/**
 * Clean, deterministic Markdown block parser handling fenced code blocks, headings,
 * GFM pipe tables, block quotes, ordered/unordered lists, horizontal rules, and paragraphs.
 */
object MarkdownParser {
    private val HEADING_RE = Regex("^(#{1,6})\\s+(.+)$")
    private val BULLET_RE = Regex("^\\s*[-*+]\\s+(.+)$")
    private val ORDERED_RE = Regex("^\\s*(\\d+)\\.\\s+(.+)$")
    private val HR_RE = Regex("^\\s*(?:---+|\\*\\*\\*+|___+)\\s*$")
    private val TABLE_SEP_RE = Regex("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)*\\|?\\s*$")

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

            // Fenced code block
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val buf = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    if (buf.isNotEmpty()) buf.append('\n')
                    buf.append(lines[i])
                    i++
                }
                if (i < lines.size) i++ // consume closing fence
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

            // Blockquote
            if (trimmed.startsWith(">")) {
                val buf = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    buf += lines[i].trim().removePrefix(">").trim()
                    i++
                }
                out += MarkdownBlock.BlockQuote(buf.joinToString("\n"))
                continue
            }

            // Unordered list
            if (BULLET_RE.matches(line)) {
                val items = mutableListOf<String>()
                while (i < lines.size) {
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
                    HEADING_RE.matches(t) || BULLET_RE.matches(cur) || ORDERED_RE.matches(cur) || HR_RE.matches(t)
                ) break
                para += t
                i++
            }
            if (para.isNotEmpty()) out += MarkdownBlock.Paragraph(para.joinToString(" "))
        }
        return out
    }

    private fun splitPipeRow(line: String): List<String> =
        line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }
}
