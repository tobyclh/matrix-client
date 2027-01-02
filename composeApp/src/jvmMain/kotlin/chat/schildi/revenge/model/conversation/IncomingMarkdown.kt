package chat.schildi.revenge.model.conversation

import com.beeper.android.messageformat.MatrixBodyParseResult
import com.beeper.android.messageformat.MatrixBodyPreFormatStyle
import com.beeper.android.messageformat.MatrixHtmlParser
import com.beeper.android.messageformat.markdown.MarkdownFeature
import com.beeper.android.messageformat.markdown.MatrixMarkdownParser
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

// Most messages are ordinary chat. Avoid an AST and a DOM for those, and leave
// the original plaintext parser in charge of bare URLs, mentions and spacing.
private val markdownHint = Regex(
    """(?:[*_`]|~~|\|\||\]\(|\]\[|<https?://|<(?:font|span)\s|^(?: {0,3})(?:#{1,6}\s|>|[-+]\s|\d{1,9}[.)]\s|---|===|\|?\s*:?-{3,}\|))""",
    setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE),
)

// Soft line breaks and paragraph wrappers alone do not justify collapsing
// whitespace in plaintext, e.g. a pasted log with underscores and arithmetic.
private val formattedTag = Regex("""<(?!/?p>|br>)[a-z]""")
private val linkSchemes = setOf("http", "https", "mailto", "matrix")

// Only synthesize Matrix color spans. Arbitrary HTML from plaintext stays escaped.
private val colorTag = Regex(
    """<(font|span)\s+(?:color\s*=|data-mx-color\s*=|style\s*=\s*["']color\s*:)\s*["']?(#[0-9a-f]{6}|#[0-9a-f]{3})\s*;?["']?>([^<>]+)</\1>""",
    RegexOption.IGNORE_CASE,
)

internal fun MatrixHtmlParser.parseIncoming(
    body: String,
    style: MatrixBodyPreFormatStyle,
    roomMention: Boolean,
): MatrixBodyParseResult {
    if (body.length !in 1..65536 || !markdownHint.containsMatchIn(body)) {
        return parsePlaintext(body, style, roomMention)
    }
    val rendered = try {
        // Use the same dialect as the composer. Do not synthesize inline image
        // fetches from plaintext. The Matrix renderer handles all interaction.
        val markdown = MatrixMarkdownParser(MarkdownFeature.ALL - MarkdownFeature.IMAGE, style)
        val html = markdown.toHtml(body, emptyList())
        val colors = colorTag.containsMatchIn(body)
        if (colors || formattedTag.containsMatchIn(html)) {
            val doc = Jsoup.parseBodyFragment(html)
            doc.checkLinkTargets()
            if (colors) doc.applyTextColors()
            parseHtml(doc, style, roomMention)
        } else null
    } catch (_: RuntimeException) {
        // One malformed message should not break the entire conversation.
        null
    } catch (_: StackOverflowError) {
        // Excessively nested Markdown.
        null
    }
    return rendered?.takeIf { it.text.isNotBlank() || it.inlineTables.isNotEmpty() }
        ?: parsePlaintext(body, style, roomMention)
}

private fun Document.checkLinkTargets() {
    for (link in select("a[href]")) {
        val href = link.attr("href")
        if (href.substringBefore(':', "").lowercase() !in linkSchemes || href.any { it.isISOControl() }) {
            // The Markdown parser replaces blocked schemes with "#".
            if (href != "#") link.after(TextNode(" ($href)"))
            link.unwrap()
        }
    }
}

private fun Document.applyTextColors() {
    for (element in body().getAllElements()) {
        if (element.closest("code,pre") != null) continue
        for (node in element.textNodes()) {
            val text = node.wholeText
            var offset = 0
            for (match in colorTag.findAll(text)) {
                val (_, color, label) = match.destructured
                val hex = if (color.length == 4) {
                    "#" + color.drop(1).toList().joinToString("") { "$it$it" }
                } else color
                node.before(TextNode(text.substring(offset, match.range.first)))
                node.before(Element("span").attr("data-mx-color", hex).text(label))
                offset = match.range.last + 1
            }
            if (offset > 0) node.text(text.substring(offset))
        }
    }
}
