package com.cybrdelic.antigravity.core.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test
    fun `parses headings code blocks tables lists alerts checklists and media embeds cleanly`() {
        val md = """
            # Release Notes

            > [!TIP]
            > Fast multi-module build.

            - [x] Real refractive glass
            - [ ] Optional bridge cutover

            ![Hero Render](file:///C:/renders/hero.png)
            [Demo Clip](/api/conversations/c1/file?path=demo.mp4&raw=1)
            [Voice Note](notes/clip.mp3)

            ```kotlin
            val ok = true
            ```

            | Col A | Col B |
            | --- | --- |
            | 1 | 2 |
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertTrue(blocks.any { it is MarkdownBlock.Heading && it.level == 1 && it.text == "Release Notes" })
        assertTrue(blocks.any { it is MarkdownBlock.Alert && it.type == "TIP" })
        val cl = blocks.filterIsInstance<MarkdownBlock.Checklist>().first()
        assertEquals(listOf(true to "Real refractive glass", false to "Optional bridge cutover"), cl.items)
        val media = blocks.filterIsInstance<MarkdownBlock.MediaEmbed>()
        assertEquals(3, media.size)
        assertEquals("image", media[0].kind)
        assertEquals("video", media[1].kind)
        assertEquals("audio", media[2].kind)
        assertTrue(blocks.any { it is MarkdownBlock.CodeBlock && it.language == "kotlin" })
        assertTrue(blocks.any { it is MarkdownBlock.Table && it.headers == listOf("Col A", "Col B") })
    }

    @Test
    fun `parses carousel slides`() {
        val md = """
            ````carousel
            ![Before](a.png)
            <!-- slide -->
            ![After](b.png)
            ````
        """.trimIndent()
        val blocks = MarkdownParser.parse(md)
        val carousel = blocks.filterIsInstance<MarkdownBlock.Carousel>().first()
        assertEquals(2, carousel.slides.size)
    }
}
