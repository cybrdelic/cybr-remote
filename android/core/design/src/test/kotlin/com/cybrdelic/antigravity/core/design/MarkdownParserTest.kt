package com.cybrdelic.antigravity.core.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `parses headings, code fences, lists, quotes, and tables cleanly`() {
        val md = """
            # Architecture Overview

            A concise paragraph with `inline_code`.

            ```kotlin
            val x = 42
            ```

            - First bullet
            - Second bullet

            > Quiet callout

            | Module | Role |
            | --- | --- |
            | :core:model | DTOs |
            | :core:network | OkHttp |
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(6, blocks.size)
        assertEquals(MarkdownBlock.Heading(1, "Architecture Overview"), blocks[0])
        assertTrue(blocks[1] is MarkdownBlock.Paragraph)
        assertEquals(MarkdownBlock.CodeBlock("kotlin", "val x = 42"), blocks[2])
        assertEquals(MarkdownBlock.BulletList(listOf("First bullet", "Second bullet")), blocks[3])
        assertEquals(MarkdownBlock.BlockQuote("Quiet callout"), blocks[4])
        val tbl = blocks[5] as MarkdownBlock.Table
        assertEquals(listOf("Module", "Role"), tbl.headers)
        assertEquals(2, tbl.rows.size)
    }
}
