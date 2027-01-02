package chat.schildi.revenge.model.conversation

import androidx.compose.ui.text.font.FontWeight
import com.beeper.android.messageformat.MatrixBodyAnnotations
import io.element.android.libraries.matrix.api.timeline.item.event.FormattedBody
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageFormat
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import kotlin.test.*

class IncomingMarkdownTest {
    private fun render(body: String) = ParsedBodies().parse(body, false, false)

    @Test fun labeledLinkAndEmphasisSurviveCachedAndUncachedRendering() {
        val url = "http://example.org:38167/demo/clip/?frame=478&mode=full"
        val raw = "Merged **one timeline**.\n\n[Refresh the viewer]($url) to see it."
        val event = MessageContent(raw, null, false, null, TextMessageType(raw, null))
        val cache = ParsedBodies()
        for (result in listOf(event.messageMetadata(), event.messageMetadata(cache = cache))) {
            val text = assertNotNull(result.preFormattedContent)
            assertEquals("Merged one timeline.\n\nRefresh the viewer to see it.", text.text.text)
            assertEquals(listOf(url), text.extractUrls())
            assertTrue(text.text.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        }
        val first = cache.parse(raw, false, false)
        cache.beginBatch()
        assertSame(first, cache.parse(raw, false, false))
    }

    @Test fun explicitHtmlWinsAndPlainChatStaysPlain() {
        val formatted = FormattedBody(MessageFormat.HTML, "<strong>**literal**</strong>")
        val event = MessageContent("fallback", null, false, null, TextMessageType("fallback", formatted))
        assertEquals("**literal**", event.messageMetadata().preFormattedContent?.text?.text)
        val raw = "foo_bar_baz  2 * 4 = 8\n  indented"
        assertEquals(raw, render(raw).text.text)
        assertEquals("https://example.org/a_b", render("https://example.org/a_b").extractUrls().single())
    }

    @Test fun blocksAndLiteralCode() {
        val text = render("# Results\n\n- *one*\n- ~~two~~\n\n> quoted\n\n```kt\n**plain**\n```").text
        for (tag in listOf(MatrixBodyAnnotations.HEADING, MatrixBodyAnnotations.UNORDERED_LIST_ITEM,
            MatrixBodyAnnotations.BLOCK_QUOTE, MatrixBodyAnnotations.BLOCK_CODE)) {
            assertTrue(text.getStringAnnotations(tag, 0, text.length).isNotEmpty(), tag)
        }
        assertContains(text.text, "**plain**")
        assertTrue(render("A | B\n---|---\n1 | 2").inlineTables.isNotEmpty())
    }

    @Test fun colorSpansAndUntrustedText() {
        val raw = "<font color=\"#f30\">red</font> <span data-mx-color=\"#112233\">test</span>"
        val text = render(raw).text
        assertEquals("red test", text.text)
        assertEquals(2, text.getStringAnnotations(MatrixBodyAnnotations.SPAN, 0, text.length).size)
        assertEquals(raw, render("`$raw`").text.text)
        assertTrue(render("[danger](javascript:alert)").extractUrls().isEmpty())
        assertContains(render("<b>literal</b> **yes**").text.text, "<b>literal</b>")
        assertTrue(render("![image](https://example.org/asset)").inlineImages.isEmpty())
    }
}
