package com.openmausbot.companion.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** The quote the composer prefixes is a pure function, so it is pinned here. */
class ReplyQuoteTest {
    @Test
    fun `whitespace and newlines collapse to one space`() {
        assertEquals("a b c", ReplyQuote.snippet("a\n\n  b\t\nc"))
        assertEquals("hello world", ReplyQuote.snippet("  hello \n world  \n"))
        assertEquals("a b", ReplyQuote.snippet("a  b"))
    }

    @Test
    fun `snippet cuts at 120 characters after trim`() {
        val collapsed = " ".repeat(10) + "a".repeat(130) + "\n"
        val cut = ReplyQuote.snippet(collapsed)
        assertEquals(ReplyQuote.SNIPPET_MAX, cut.length)
        assertEquals("a".repeat(ReplyQuote.SNIPPET_MAX), cut)
        assertEquals("a".repeat(120), ReplyQuote.snippet("a".repeat(200)))
    }

    @Test
    fun `an empty snippet leaves the typed text untouched`() {
        assertEquals("hello", ReplyQuote.outgoing("", "hello"))
        assertEquals("", ReplyQuote.outgoing("", ""))
    }

    @Test
    fun `a snippet is quoted above the typed text`() {
        assertEquals("> line\n\nhello", ReplyQuote.outgoing("line", "hello"))
    }

    @Test
    fun `previewSpans renders inline formatting and links without raw markdown syntax`() {
        val spans = InlineMarkdown.previewSpans(
            "**bold** *italic* `code` ~~strike~~ [the docs](https://example.com/a)",
        )
        assertEquals("bold italic code strike the docs", InlineMarkdown.plain(spans))
        assertEquals(setOf(InlineStyle.BOLD), spans[0].styles)
        assertEquals(setOf(InlineStyle.ITALIC), spans[2].styles)
        assertEquals(setOf(InlineStyle.CODE), spans[4].styles)
        assertEquals(setOf(InlineStyle.STRIKE), spans[6].styles)
        assertEquals("the docs", spans[8].text)
        assertEquals("https://example.com/a", spans[8].link)
    }

    @Test
    fun `previewSpans flattens blocks skips rules and keeps fenced code unparsed`() {
        val markdown = """
            ### タイトル
            - 項目A
            1. 項目B
            > 引用テキスト
            ---
            ```kotlin
            **not bold**
            val x = 1
            ```
            | 列1 | 列2 |
            | --- | --- |
            | 値1 | `値2` |
        """.trimIndent()

        val spans = InlineMarkdown.previewSpans(markdown)
        val plain = InlineMarkdown.plain(spans)
        assertEquals(
            "タイトル • 項目A 1. 項目B 引用テキスト **not bold** val x = 1 列1 | 列2 値1 | 値2",
            plain,
        )
        val fenced = spans.first { it.text == "**not bold** val x = 1" }
        assertEquals(setOf(InlineStyle.CODE), fenced.styles)
        val inlineCode = spans.first { it.text == "値2" }
        assertEquals(setOf(InlineStyle.CODE), inlineCode.styles)
    }

    @Test
    fun `previewSpans parses formatting and links extending past 120 characters`() {
        val prefix = "a".repeat(115) + " "
        val source = "$prefix**bold beyond limit** and [open guide](https://example.com/very/long/path)"
        val spans = InlineMarkdown.previewSpans(source)
        val plain = InlineMarkdown.plain(spans)
        assertEquals("${prefix}bold beyond limit and open guide", plain)
        assertEquals(setOf(InlineStyle.BOLD), spans.first { it.text == "bold beyond limit" }.styles)
        assertEquals("https://example.com/very/long/path", spans.first { it.text == "open guide" }.link)
    }

    @Test
    fun `previewSpans collapses whitespace while preserving spaces around styled spans`() {
        val spans = InlineMarkdown.previewSpans("a \n **b** \t c")
        assertEquals(
            listOf(
                InlineSpan("a "),
                InlineSpan("b", setOf(InlineStyle.BOLD)),
                InlineSpan(" c"),
            ),
            spans,
        )
    }
}
