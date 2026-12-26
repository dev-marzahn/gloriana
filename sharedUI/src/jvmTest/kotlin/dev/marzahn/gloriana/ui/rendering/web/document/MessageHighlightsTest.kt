package dev.marzahn.gloriana.ui.rendering.web.document

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MessageHighlightsTest {
  private fun bodyOf(html: String): Element {
    val section = "<details open><summary>Status</summary><div id='story'>$html</div></details>"
    val tree = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(section)).tree
    return requireNotNull(Ksoup.parse(WebDocument.build(tree).html).getElementById("story"))
  }

  private fun Element.texts(selector: String): List<String> = select(selector).map { it.wholeText() }

  @Test
  fun `dialogue between quotes becomes a dialogue span that keeps its quotes`() {
    val body = bodyOf("""<p>She said "Two crossings." and left.</p>""")

    assertEquals(listOf("\"Two crossings.\""), body.texts("span.gl-dialogue"))
    assertEquals("She said \"Two crossings.\" and left.", body.selectFirst("p")?.wholeText())
  }

  @Test
  fun `curly quotes are dialogue too`() {
    val body = bodyOf("<p>He asked “Which way?” twice.</p>")

    assertEquals(listOf("“Which way?”"), body.texts("span.gl-dialogue"))
  }

  @Test
  fun `narration between single asterisks becomes a narration span with the asterisks hidden`() {
    val body = bodyOf("<p>*Mira turns the ledger.* Then speaks.</p>")

    assertEquals(listOf("Mira turns the ledger."), body.texts("span.gl-narration"))
    assertEquals("Mira turns the ledger. Then speaks.", body.selectFirst("p")?.wholeText())
  }

  @Test
  fun `a quote inside raw narration carries both classes so it keeps the italics`() {
    val body = bodyOf("""<p>*She whispers "now" and leaves.*</p>""")

    assertEquals(listOf("She whispers ", "\"now\"", " and leaves."), body.texts("span.gl-narration"))
    assertEquals(listOf("\"now\""), body.texts("span.gl-narration.gl-dialogue"))
  }

  @Test
  fun `an em element is narration and a quote inside it is dialogue`() {
    val body = bodyOf("""<p><em>She whispers "now" and leaves.</em></p>""")

    assertEquals(1, body.select("em.gl-narration").size)
    assertEquals(listOf("\"now\""), body.texts("em span.gl-dialogue"))
  }

  @Test
  fun `dialogue crosses inline elements inside one paragraph`() {
    val body = bodyOf("""<p>"Look <b>here</b> now" she said.</p>""")

    assertEquals(listOf("\"Look ", "here", " now\""), body.texts("span.gl-dialogue"))
    assertEquals(1, body.select("b > span.gl-dialogue").size)
  }

  @Test
  fun `a quote left open at the end of a paragraph is not dialogue`() {
    val body = bodyOf("""<p>"Never closed</p><p>closed later"</p>""")

    assertTrue(body.select(".gl-dialogue").isEmpty())
  }

  @Test
  fun `source line breaks inside a paragraph do not end dialogue`() {
    val body = bodyOf(listOf("""<p>"one""", "", """two"</p>""").joinToString("\n"))

    assertEquals(listOf("\"one two\""), body.texts("span.gl-dialogue"))
  }

  @Test
  fun `code and pre are never highlighted and are left byte for byte`() {
    val body = bodyOf(
      """<p>Use <code>"not dialogue" *not italic*</code> here "yes"</p><pre>"also not" *also not*</pre>""",
    )

    assertEquals("\"not dialogue\" *not italic*", body.selectFirst("code")?.html()?.replace("&quot;", "\""))
    assertTrue(body.select("code span, pre span").isEmpty())
    assertEquals("\"also not\" *also not*", body.selectFirst("pre")?.wholeText())
    assertEquals(listOf("\"yes\""), body.texts("span.gl-dialogue"))
  }

  @Test
  fun `a quote spanning a code element still closes around it`() {
    val body = bodyOf("""<p>"before <code>x</code> after"</p>""")

    assertEquals(listOf("\"before ", " after\""), body.texts("span.gl-dialogue"))
  }

  @Test
  fun `scripts see the original section text in a single node`() {
    val html = """<details><p>*wait* "Here"</p></details>""" +
      "<script>let line = document.querySelector('p').firstChild;</script>"
    val tree = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html)).tree
    fun paragraph(scripts: Boolean) = Ksoup.parse(WebDocument.build(tree, javaScriptRequested = scripts).html)
      .select("p").single()

    assertEquals("*wait* \"Here\"", paragraph(true).textNodes().single().getWholeText())
    assertEquals(listOf("wait"), paragraph(false).texts("span.gl-narration"))
  }

  @Test
  fun `script and style text is untouched and no script is added`() {
    val html = """<style>.a{content:"x"}</style><script>var s = "a *b* c";</script><p>"hi"</p>"""
    val body = bodyOf(html)

    assertEquals(".a{content:\"x\"}", body.selectFirst("style")?.data())
    assertEquals("var s = \"a *b* c\";", body.selectFirst("script")?.data())
    assertEquals(1, body.select("script").size)
    assertTrue(body.select("script span, style span").isEmpty())
  }

  @Test
  fun `text under an author colour is marked so the author colour wins`() {
    val body = bodyOf("""<p><span style="color:#0b5394"><em>Water</em> "Blue"</span> "plain"</p>""")

    assertEquals(listOf("Water"), body.texts("em.gl-narration.gl-authored"))

    assertEquals(listOf("\"Blue\""), body.texts("span.gl-dialogue.gl-authored"))
    assertEquals(listOf("\"plain\""), body.texts("span.gl-dialogue:not(.gl-authored)"))
  }

  @Test
  fun `a font colour attribute counts as an author colour`() {
    val body = bodyOf("""<p><font color="#0b5394">"Blue"</font></p>""")

    assertEquals(listOf("\"Blue\""), body.texts("span.gl-dialogue.gl-authored"))
  }

  @Test
  fun `a background colour alone is not an author text colour`() {
    val body = bodyOf("""<p><span style="background-color:#ffee00">"Marked"</span></p>""")

    assertEquals(listOf("\"Marked\""), body.texts("span.gl-dialogue"))
    assertTrue(body.select(".gl-authored").isEmpty())
  }

  @Test
  fun `text without dialogue or narration keeps its nodes untouched`() {
    val html = "<p>Plain <b>bold</b> text.</p>"
    val body = bodyOf(html)

    assertEquals(html, body.html().replace("\n", ""))
  }

  @Test
  fun `building a page leaves the tree's own html unchanged`() {
    val tree = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml("""<p>"hi" *there*</p>""")).tree
    WebDocument.build(tree)

    assertTrue(tree.freshBody().select(".gl-dialogue, .gl-narration").isEmpty())
    assertTrue("*there*" in tree.freshBody().html())
  }
}
