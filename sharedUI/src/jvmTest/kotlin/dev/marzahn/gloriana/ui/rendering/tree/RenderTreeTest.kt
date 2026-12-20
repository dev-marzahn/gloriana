package dev.marzahn.gloriana.ui.rendering.tree

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val EXCESSIVE_DEPTH = MAX_NESTING + 5

class RenderTreeTest {
  @Test
  fun `markdown renders gfm tables, strikethrough, alerts and code`() {
    val markdown = """
      |Name|Score|
      |:---|---:|
      |Aria|10|

      ~~old~~ **new**

      > [!NOTE]
      > Remember this
    """.trimIndent()

    val result = RenderTree.parseMarkdown(markdown)
    val parsed = assertIs<RenderTreeResult.Parsed>(result)
    val body = parsed.tree.freshBody()

    assertEquals(1, body.select("table").size)
    assertEquals("right", body.select("td")[1].attr("align"))
    assertEquals("old", body.select("del").text())
    assertEquals("new", body.select("strong").text())
    assertTrue(body.select("blockquote").text().contains("[!NOTE]"))
  }

  @Test
  fun `script tags and real event handlers count as scripts but unrelated attributes do not`() {
    fun treeOf(html: String) = assertIs<RenderTreeResult.Parsed>(RenderTree.parseMarkdown(html)).tree

    val scripted = treeOf("<div>hi</div><script>x()</script>")
    val handled = treeOf("<button onclick=\"x()\">Tap</button>")
    val plain = treeOf("<div one=\"1\" only=\"yes\">Plain</div>")

    assertTrue(scripted.containsScript)
    assertTrue(handled.containsScript)
    assertFalse(plain.containsScript)
  }

  @Test
  fun `leading style and script stay in body for classification`() {
    val html = "<style>.a { color: red; }</style><script>alert(1)</script><p>hi</p>"
    val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html))
    val tagNames = parsed.tree.freshBody().children().map { it.normalName() }
    assertEquals(listOf("style", "script", "p"), tagNames)
  }

  @Test
  fun `textNodesOutsideCode collects prose in order and skips code and pre`() {
    val html = "<p>Hello <em>world</em> <code>skip()</code>!</p><pre>block()</pre><p>Done</p>"
    val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html))
    val texts = parsed.tree.textNodesOutsideCode().map { it.getWholeText() }
    assertEquals(listOf("Hello ", "world", " ", "!", "Done"), texts)
  }

  @Test
  fun `excessive markdown nesting fails with NestingTooDeep`() {
    val deepQuotes = "> ".repeat(EXCESSIVE_DEPTH) + "text"
    val result = RenderTree.parseMarkdown(deepQuotes)
    assertEquals(RenderTreeResult.Failed(ParseFailureReason.NestingTooDeep), result)
  }

  @Test
  fun `excessive html nesting fails with NestingTooDeep`() {
    val deepDivs = "<div>".repeat(EXCESSIVE_DEPTH) + "text" + "</div>".repeat(EXCESSIVE_DEPTH)
    val result = RenderTree.parseHtml(deepDivs)
    assertEquals(RenderTreeResult.Failed(ParseFailureReason.NestingTooDeep), result)
  }

  @Test
  fun `positioned html keeps user body inside generated body with tracked source ranges`() {
    val html = "<body><b>hi</b></body>"
    val tree = RenderTree.parsePositionedHtml(html)
    val userBody = tree.body.children().single()
    assertEquals("body", userBody.normalName())
    assertEquals(0, userBody.sourceRange().startPos())
    assertEquals(html.length, userBody.endSourceRange().endPos())
  }

  @Test
  fun `spanOf bounds end-of-input ranges to html length and returns null for untracked ranges`() {
    val html = "<div>hello <span style=\"color: red"
    val tree = RenderTree.parsePositionedHtml(html)
    val div = tree.body.children().single()
    assertEquals(html.length + 1, div.endSourceRange().endPos())
    assertEquals(SourceSpan(0, 5), tree.spanOf(div.sourceRange()))
    assertEquals("<div>", tree.slice(div.sourceRange()))
    assertEquals(SourceSpan(html.length, html.length), tree.spanOf(div.endSourceRange()))
    assertFalse(tree.body.sourceRange().isTracked())
    assertNull(tree.spanOf(tree.body.sourceRange()))
    assertEquals("", tree.slice(tree.body.sourceRange()))
  }
}
