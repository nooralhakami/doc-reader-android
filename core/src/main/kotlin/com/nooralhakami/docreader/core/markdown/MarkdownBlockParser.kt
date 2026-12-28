package com.nooralhakami.docreader.core.markdown

import com.nooralhakami.docreader.core.text.ArabicTextUtils
import com.nooralhakami.docreader.core.text.TextDirectionHint
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser

/**
 * Inline styling span emitted by [MarkdownBlockParser].
 * Pure Kotlin so `:core` has zero dependency on Android or Compose.
 */
data class InlineSpan(
    val start: Int,
    val end: Int,
    val style: SpanStyleType,
    val target: String? = null,
)

enum class SpanStyleType {
    BOLD,
    ITALIC,
    CODE,
    STRIKETHROUGH,
    LINK,
}

data class StyledText(
    val text: String,
    val spans: List<InlineSpan> = emptyList(),
)

enum class TableAlignment {
    START,
    CENTER,
    END,
}

/**
 * Flat, virtualizable Markdown block model for Compose `LazyColumn`.
 * Never puts an entire document inside one composable.
 */
sealed class MarkdownBlock {
    abstract val id: Int
    abstract val plainText: String

    data class HeadingBlock(
        override val id: Int,
        val level: Int,
        val content: StyledText,
        val direction: TextDirectionHint,
    ) : MarkdownBlock() {
        override val plainText: String get() = content.text
    }

    data class ParagraphBlock(
        override val id: Int,
        val content: StyledText,
        val direction: TextDirectionHint,
    ) : MarkdownBlock() {
        override val plainText: String get() = content.text
    }

    data class CodeBlock(
        override val id: Int,
        val language: String,
        val code: String,
    ) : MarkdownBlock() {
        override val plainText: String get() = code
    }

    data class QuoteBlock(
        override val id: Int,
        val content: StyledText,
        val direction: TextDirectionHint,
    ) : MarkdownBlock() {
        override val plainText: String get() = content.text
    }

    data class ListItemBlock(
        override val id: Int,
        val ordered: Boolean,
        val orderNumber: Int,
        val depth: Int,
        val content: StyledText,
        val isTask: Boolean,
        val isChecked: Boolean,
        val direction: TextDirectionHint,
    ) : MarkdownBlock() {
        override val plainText: String get() = content.text
    }

    data class TableBlockModel(
        override val id: Int,
        val headers: List<StyledText>,
        val rows: List<List<StyledText>>,
        val alignments: List<TableAlignment>,
    ) : MarkdownBlock() {
        override val plainText: String
            get() = buildString {
                headers.forEach { append(it.text).append(' ') }
                rows.forEach { row -> row.forEach { append(it.text).append(' ') } }
            }
    }

    data class ImageBlock(
        override val id: Int,
        val alt: String,
        val source: String,
    ) : MarkdownBlock() {
        override val plainText: String get() = alt
    }

    data class RuleBlock(
        override val id: Int,
    ) : MarkdownBlock() {
        override val plainText: String get() = ""
    }
}

data class MarkdownTocEntry(
    val blockIndex: Int,
    val level: Int,
    val title: String,
)

data class ParsedMarkdownDocument(
    val blocks: List<MarkdownBlock>,
    val toc: List<MarkdownTocEntry>,
    val dominantDirection: TextDirectionHint,
)

/**
 * CommonMark + GFM parser built on `org.commonmark:commonmark:0.33.0` (BSD-2-Clause).
 * For multi-megabyte documents, [parseChunked] splits cleanly on top-level blank-line/fence
 * boundaries so memory stays low and the first screen renders immediately.
 */
object MarkdownBlockParser {

    private val extensions = listOf(
        TablesExtension.create(),
        StrikethroughExtension.create(),
        TaskListItemsExtension.create(),
        AutolinkExtension.create(),
    )

    private val parser: Parser = Parser.builder()
        .extensions(extensions)
        .build()

    /**
     * Parses a Markdown string into flat virtualizable blocks and heading TOC.
     */
    fun parse(markdown: String): ParsedMarkdownDocument {
        if (markdown.isEmpty()) {
            return ParsedMarkdownDocument(emptyList(), emptyList(), TextDirectionHint.NEUTRAL)
        }
        val blocks = ArrayList<MarkdownBlock>()
        val toc = ArrayList<MarkdownTocEntry>()
        var nextId = 0

        if (markdown.length <= CHUNK_TARGET_CHARS) {
            parseChunkInto(markdown, blocks, toc, { nextId++ })
        } else {
            // Split large Markdown (e.g., 5 MB) outside fenced code blocks so parsing stays fast & bounded
            for (chunk in splitIntoSafeChunks(markdown, CHUNK_TARGET_CHARS)) {
                parseChunkInto(chunk, blocks, toc, { nextId++ })
            }
        }

        val sample = if (markdown.length > 8192) markdown.substring(0, 8192) else markdown
        return ParsedMarkdownDocument(
            blocks = blocks,
            toc = toc,
            dominantDirection = ArabicTextUtils.detectDirection(sample),
        )
    }

    /**
     * Splits a large Markdown document into safe chunks that never break inside a fenced code block.
     */
    internal fun splitIntoSafeChunks(markdown: String, targetSize: Int = CHUNK_TARGET_CHARS): List<String> {
        val chunks = ArrayList<String>()
        var start = 0
        val len = markdown.length
        var inFence = false
        var fenceChar = '`'
        var pos = 0
        var lastSafeBreak = 0

        while (pos < len) {
            val lineEnd = markdown.indexOf('\n', pos).let { if (it == -1) len else it + 1 }
            val lineLen = lineEnd - pos
            val trimmedStart = skipSpaces(markdown, pos, lineEnd, max = 3)
            if (trimmedStart < lineEnd) {
                val c = markdown[trimmedStart]
                if (c == '`' || c == '~') {
                    var count = 0
                    var k = trimmedStart
                    while (k < lineEnd && markdown[k] == c) {
                        count++
                        k++
                    }
                    if (count >= 3) {
                        if (!inFence) {
                            inFence = true
                            fenceChar = c
                        } else if (c == fenceChar) {
                            inFence = false
                        }
                    }
                } else if (!inFence && isBlankRange(markdown, pos, lineEnd)) {
                    lastSafeBreak = lineEnd
                }
            } else if (!inFence && lineLen > 0) {
                lastSafeBreak = lineEnd
            }

            if (!inFence && (lineEnd - start) >= targetSize && lastSafeBreak > start) {
                chunks.add(markdown.substring(start, lastSafeBreak))
                start = lastSafeBreak
            }
            pos = lineEnd
        }

        if (start < len) {
            chunks.add(markdown.substring(start, len))
        }
        return chunks
    }

    private fun parseChunkInto(
        chunk: String,
        outBlocks: MutableList<MarkdownBlock>,
        outToc: MutableList<MarkdownTocEntry>,
        idGen: () -> Int,
    ) {
        val document = parser.parse(chunk)
        var child = document.firstChild
        while (child != null) {
            emitTopLevelBlock(child, outBlocks, outToc, idGen, depth = 0)
            child = child.next
        }
    }

    private fun emitTopLevelBlock(
        node: Node,
        outBlocks: MutableList<MarkdownBlock>,
        outToc: MutableList<MarkdownTocEntry>,
        idGen: () -> Int,
        depth: Int,
    ) {
        when (node) {
            is Heading -> {
                val content = collectInlineText(node)
                val dir = ArabicTextUtils.detectDirection(content.text)
                val blockIdx = outBlocks.size
                outBlocks.add(MarkdownBlock.HeadingBlock(idGen(), node.level.coerceIn(1, 6), content, dir))
                if (content.text.isNotBlank()) {
                    outToc.add(MarkdownTocEntry(blockIdx, node.level.coerceIn(1, 6), content.text.trim()))
                }
            }

            is Paragraph -> {
                // Standalone image paragraph -> emit ImageBlock directly for crisp card rendering
                val singleImage = node.firstChild as? Image
                if (singleImage != null && singleImage.next == null) {
                    outBlocks.add(
                        MarkdownBlock.ImageBlock(
                            id = idGen(),
                            alt = collectPlainText(singleImage),
                            source = singleImage.destination.orEmpty(),
                        )
                    )
                } else {
                    val content = collectInlineText(node)
                    if (content.text.isNotBlank()) {
                        outBlocks.add(
                            MarkdownBlock.ParagraphBlock(
                                id = idGen(),
                                content = content,
                                direction = ArabicTextUtils.detectDirection(content.text),
                            )
                        )
                    }
                }
            }

            is FencedCodeBlock -> {
                outBlocks.add(
                    MarkdownBlock.CodeBlock(
                        id = idGen(),
                        language = node.info?.trim()?.substringBefore(' ').orEmpty(),
                        code = node.literal.orEmpty().trimEnd('\n'),
                    )
                )
            }

            is IndentedCodeBlock -> {
                outBlocks.add(
                    MarkdownBlock.CodeBlock(
                        id = idGen(),
                        language = "",
                        code = node.literal.orEmpty().trimEnd('\n'),
                    )
                )
            }

            is BlockQuote -> {
                val sb = StringBuilder()
                val spans = ArrayList<InlineSpan>()
                var first = true
                var qChild = node.firstChild
                while (qChild != null) {
                    if (!first) sb.append('\n')
                    first = false
                    val childStyled = collectInlineText(qChild)
                    val base = sb.length
                    sb.append(childStyled.text)
                    childStyled.spans.forEach { sp ->
                        spans.add(sp.copy(start = base + sp.start, end = base + sp.end))
                    }
                    qChild = qChild.next
                }
                val text = sb.toString()
                outBlocks.add(
                    MarkdownBlock.QuoteBlock(
                        id = idGen(),
                        content = StyledText(text, spans),
                        direction = ArabicTextUtils.detectDirection(text),
                    )
                )
            }

            is BulletList -> emitList(node, ordered = false, startNum = 1, outBlocks, outToc, idGen, depth)
            is OrderedList -> emitList(node, ordered = true, startNum = node.markerStartNumber, outBlocks, outToc, idGen, depth)

            is TableBlock -> emitTable(node, outBlocks, idGen)

            is ThematicBreak -> outBlocks.add(MarkdownBlock.RuleBlock(idGen()))

            is HtmlBlock -> {
                val raw = node.literal.orEmpty().trim()
                if (raw.isNotEmpty()) {
                    outBlocks.add(MarkdownBlock.CodeBlock(idGen(), language = "html", code = raw))
                }
            }

            else -> {
                val text = collectInlineText(node)
                if (text.text.isNotBlank()) {
                    outBlocks.add(
                        MarkdownBlock.ParagraphBlock(
                            id = idGen(),
                            content = text,
                            direction = ArabicTextUtils.detectDirection(text.text),
                        )
                    )
                }
            }
        }
    }

    private fun emitList(
        listNode: Node,
        ordered: Boolean,
        startNum: Int,
        outBlocks: MutableList<MarkdownBlock>,
        outToc: MutableList<MarkdownTocEntry>,
        idGen: () -> Int,
        depth: Int,
    ) {
        var idx = startNum
        var item = listNode.firstChild
        while (item != null) {
            if (item is ListItem) {
                var isTask = false
                var isChecked = false
                val sb = StringBuilder()
                val spans = ArrayList<InlineSpan>()
                val nestedLists = ArrayList<Node>()

                var child = item.firstChild
                while (child != null) {
                    when (child) {
                        is TaskListItemMarker -> {
                            isTask = true
                            isChecked = child.isChecked
                        }
                        is BulletList, is OrderedList -> nestedLists.add(child)
                        else -> {
                            if (sb.isNotEmpty()) sb.append('\n')
                            val styled = collectInlineText(child)
                            val base = sb.length
                            sb.append(styled.text)
                            styled.spans.forEach { sp ->
                                spans.add(sp.copy(start = base + sp.start, end = base + sp.end))
                            }
                        }
                    }
                    child = child.next
                }

                val text = sb.toString()
                outBlocks.add(
                    MarkdownBlock.ListItemBlock(
                        id = idGen(),
                        ordered = ordered,
                        orderNumber = idx,
                        depth = depth,
                        content = StyledText(text, spans),
                        isTask = isTask,
                        isChecked = isChecked,
                        direction = ArabicTextUtils.detectDirection(text),
                    )
                )

                for (nested in nestedLists) {
                    emitTopLevelBlock(nested, outBlocks, outToc, idGen, depth + 1)
                }
                idx++
            }
            item = item.next
        }
    }

    private fun emitTable(
        table: TableBlock,
        outBlocks: MutableList<MarkdownBlock>,
        idGen: () -> Int,
    ) {
        val headers = ArrayList<StyledText>()
        val rows = ArrayList<List<StyledText>>()
        val alignments = ArrayList<TableAlignment>()

        var section = table.firstChild
        while (section != null) {
            when (section) {
                is TableHead -> {
                    val row = section.firstChild as? TableRow
                    var cell = row?.firstChild
                    while (cell != null) {
                        if (cell is TableCell) {
                            headers.add(collectInlineText(cell))
                            alignments.add(
                                when (cell.alignment) {
                                    TableCell.Alignment.CENTER -> TableAlignment.CENTER
                                    TableCell.Alignment.RIGHT -> TableAlignment.END
                                    else -> TableAlignment.START
                                }
                            )
                        }
                        cell = cell.next
                    }
                }
                is TableBody -> {
                    var row = section.firstChild
                    while (row != null) {
                        if (row is TableRow) {
                            val rowCells = ArrayList<StyledText>()
                            var cell = row.firstChild
                            while (cell != null) {
                                if (cell is TableCell) {
                                    rowCells.add(collectInlineText(cell))
                                }
                                cell = cell.next
                            }
                            rows.add(rowCells)
                        }
                        row = row.next
                    }
                }
            }
            section = section.next
        }

        if (headers.isNotEmpty() || rows.isNotEmpty()) {
            outBlocks.add(
                MarkdownBlock.TableBlockModel(
                    id = idGen(),
                    headers = headers,
                    rows = rows,
                    alignments = alignments,
                )
            )
        }
    }

    private fun collectInlineText(root: Node): StyledText {
        val sb = StringBuilder()
        val spans = ArrayList<InlineSpan>()

        fun walk(node: Node) {
            var child = node.firstChild
            while (child != null) {
                when (child) {
                    is Text -> sb.append(child.literal)
                    is Code -> {
                        val start = sb.length
                        sb.append(child.literal)
                        spans.add(InlineSpan(start, sb.length, SpanStyleType.CODE))
                    }
                    is StrongEmphasis -> {
                        val start = sb.length
                        walk(child)
                        if (sb.length > start) spans.add(InlineSpan(start, sb.length, SpanStyleType.BOLD))
                    }
                    is Emphasis -> {
                        val start = sb.length
                        walk(child)
                        if (sb.length > start) spans.add(InlineSpan(start, sb.length, SpanStyleType.ITALIC))
                    }
                    is Strikethrough -> {
                        val start = sb.length
                        walk(child)
                        if (sb.length > start) spans.add(InlineSpan(start, sb.length, SpanStyleType.STRIKETHROUGH))
                    }
                    is Link -> {
                        val start = sb.length
                        walk(child)
                        if (sb.length > start) {
                            spans.add(InlineSpan(start, sb.length, SpanStyleType.LINK, child.destination))
                        }
                    }
                    is Image -> {
                        val alt = collectPlainText(child).ifBlank { child.destination.orEmpty() }
                        sb.append("[").append(alt).append("]")
                    }
                    is SoftLineBreak -> sb.append(' ')
                    is HardLineBreak -> sb.append('\n')
                    is HtmlInline -> sb.append(child.literal)
                    is TaskListItemMarker -> Unit
                    else -> walk(child)
                }
                child = child.next
            }
        }

        if (root is Text) {
            sb.append(root.literal)
        } else {
            walk(root)
        }
        return StyledText(sb.toString(), spans)
    }

    private fun collectPlainText(node: Node): String {
        val sb = StringBuilder()
        node.accept(object : AbstractVisitor() {
            override fun visit(text: Text) {
                sb.append(text.literal)
            }
        })
        return sb.toString()
    }

    private fun skipSpaces(text: String, start: Int, end: Int, max: Int): Int {
        var i = start
        var skipped = 0
        while (i < end && skipped < max && text[i] == ' ') {
            i++
            skipped++
        }
        return i
    }

    private fun isBlankRange(text: String, start: Int, end: Int): Boolean {
        for (i in start until end) {
            val c = text[i]
            if (c != ' ' && c != '\t' && c != '\r' && c != '\n') return false
        }
        return true
    }

    private const val CHUNK_TARGET_CHARS = 64 * 1024
}
