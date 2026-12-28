package com.nooralhakami.docreader.core.markdown

import com.nooralhakami.docreader.core.text.TextDirectionHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownBlockParserTest {

    @Test
    fun parsesGfmConstructsAndArabicDirection() {
        val md = """
            # عنوان رئيسي بالعربية

            فقرة عربية مع **نص عريض** و~~مشطوب~~ و`code()` و[رابط](https://example.com).

            > اقتباس عربي مهم للتجربة.

            - [x] مهمة مكتملة
            - [ ] مهمة غير مكتملة

            | العمود الأول | العمود الثاني |
            |:--- | ---:|
            | قيمة 1 | قيمة 2 |

            ```kotlin
            fun greet() = println("Hello")
            ```

            ![صورة](local/img.png)

            ---
        """.trimIndent()

        val parsed = MarkdownBlockParser.parse(md)
        assertEquals(TextDirectionHint.RTL, parsed.dominantDirection)
        assertEquals(1, parsed.toc.size)
        assertEquals("عنوان رئيسي بالعربية", parsed.toc[0].title)

        assertTrue(parsed.blocks.any { it is MarkdownBlock.HeadingBlock && it.level == 1 })
        val para = parsed.blocks.filterIsInstance<MarkdownBlock.ParagraphBlock>().first()
        assertTrue(para.content.spans.any { it.style == SpanStyleType.BOLD })
        assertTrue(para.content.spans.any { it.style == SpanStyleType.STRIKETHROUGH })
        assertTrue(para.content.spans.any { it.style == SpanStyleType.CODE })
        assertTrue(para.content.spans.any { it.style == SpanStyleType.LINK && it.target == "https://example.com" })

        assertTrue(parsed.blocks.any { it is MarkdownBlock.QuoteBlock })
        val tasks = parsed.blocks.filterIsInstance<MarkdownBlock.ListItemBlock>()
        assertEquals(2, tasks.size)
        assertTrue(tasks[0].isTask && tasks[0].isChecked)
        assertTrue(tasks[1].isTask && !tasks[1].isChecked)

        val table = parsed.blocks.filterIsInstance<MarkdownBlock.TableBlockModel>().first()
        assertEquals(2, table.headers.size)
        assertEquals(1, table.rows.size)
        assertEquals(TableAlignment.START, table.alignments[0])
        assertEquals(TableAlignment.END, table.alignments[1])

        val code = parsed.blocks.filterIsInstance<MarkdownBlock.CodeBlock>().first()
        assertEquals("kotlin", code.language)
        assertTrue(code.code.contains("fun greet()"))

        assertTrue(parsed.blocks.any { it is MarkdownBlock.ImageBlock && it.source == "local/img.png" })
        assertTrue(parsed.blocks.any { it is MarkdownBlock.RuleBlock })
    }

    @Test
    fun emptyMarkdownReturnsEmptyDocument() {
        val parsed = MarkdownBlockParser.parse("")
        assertTrue(parsed.blocks.isEmpty())
        assertTrue(parsed.toc.isEmpty())
        assertEquals(TextDirectionHint.NEUTRAL, parsed.dominantDirection)
    }

    @Test
    fun chunkSplittingNeverBreaksFencedCodeBlock() {
        val bigCode = "```python\n" + "print('line')\n".repeat(400) + "```\n\nParagraph after.\n"
        val md = "# Start\n\n" + "Paragraph text.\n\n".repeat(2500) + bigCode
        val chunks = MarkdownBlockParser.splitIntoSafeChunks(md, targetSize = 10_000)
        assertTrue(chunks.size > 1)
        val parsed = MarkdownBlockParser.parse(md)
        val pythonBlock = parsed.blocks.filterIsInstance<MarkdownBlock.CodeBlock>().find { it.language == "python" }
        assertTrue(pythonBlock != null)
        assertEquals(400, pythonBlock!!.code.lines().size)
    }
}
