package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.testing.SentinelMono
import dev.marzahn.gloriana.ui.theme.Highlights
import dev.marzahn.gloriana.ui.theme.LightLookColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val LightColors = LightLookColors
private val Surface = LightLookColors.raised
private val DialogueColor = Color(0xFF9E1F58)
private val NarrationColor = Color(0xFF5A524C)
private val TestHighlights = Highlights(dialogue = DialogueColor, narration = NarrationColor)

class NativeTreeAndHighlightsTest {
  private fun tree(markdown: String): RenderTree =
    assertIs<RenderTreeResult.Parsed>(RenderTree.parseMarkdown(markdown)).tree

  private fun htmlTree(html: String): RenderTree =
    assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html)).tree

  private fun buildText(inlines: List<NativeInline>, surface: Color = Surface): BuiltNativeText = buildNativeText(
    inlines = inlines,
    config = NativeTextConfig(
      colors = LightColors,
      surface = surface,
      baseColor = LightColors.text,
      highlights = TestHighlights,
      opensInBrowser = "Opens in browser",
      taskDone = "Done",
      taskNotDone = "Not done",
      onLinkClick = {},
      mono = SentinelMono,
    ),
  )

  private fun AnnotatedString.colorOf(part: String): Color? {
    val start = text.indexOf(part)
    assertTrue(start >= 0, """missing "$part" in "$text"""")
    return spanStyles
      .filter { it.start <= start && start + part.length <= it.end }
      .map { it.item }
      .lastOrNull { it.color != Color.Unspecified }
      ?.color
  }

  private fun AnnotatedString.isItalic(part: String): Boolean {
    val start = text.indexOf(part)
    assertTrue(start >= 0, """missing "$part" in "$text"""")
    return spanStyles
      .filter { it.start <= start && start + part.length <= it.end }
      .any { it.item.fontStyle == FontStyle.Italic }
  }

  @Test
  fun treeHighlightsStyleNarrationAndDialogueAndSkipCodeAndPre() {
    val blocks = walkNativeTree(
      tree(
        """
        *Mira turns the ledger.* "Two crossings." Use `"not dialogue" *not italic*` here.

        ```
        "also not dialogue" *also not italic*
        ```
        """.trimIndent(),
      ),
    )

    val paragraph = assertIs<NativeBlock.TextBlock>(blocks[0])
    val built = buildText(paragraph.inlines)
    assertEquals(NarrationColor, built.text.colorOf("Mira turns the ledger."))
    assertTrue(built.text.isItalic("Mira turns the ledger."))
    assertEquals(DialogueColor, built.text.colorOf("\"Two crossings.\""))
    assertEquals(LightColors.text, built.text.colorOf("\"not dialogue\" *not italic*"))
    assertTrue(!built.text.isItalic("\"not dialogue\" *not italic*"))

    val pre = assertIs<NativeBlock.Preformatted>(blocks[1])
    assertEquals("\"also not dialogue\" *also not italic*", pre.text)
  }

  @Test
  fun quoteInsideEmTakesDialogueColourAndKeepsItalic() {
    val blocks = walkNativeTree(tree("""*She whispers "now" and leaves.*"""))
    val paragraph = assertIs<NativeBlock.TextBlock>(assertIs<NativeBlock.TextBlock>(blocks.single()))
    val built = buildText(paragraph.inlines)

    assertEquals(DialogueColor, built.text.colorOf("\"now\""))
    assertTrue(built.text.isItalic("\"now\""))
    assertEquals(NarrationColor, built.text.colorOf("and leaves."))
    assertTrue(built.text.isItalic("and leaves."))
  }

  @Test
  fun codeInsideEmNeverTakesNarrationHighlight() {
    val blocks = walkNativeTree(htmlTree("""<p><em>before <code>"raw"</code> after</em></p>"""))
    val paragraph = assertIs<NativeBlock.TextBlock>(blocks.single())
    val built = buildText(paragraph.inlines)

    assertEquals(LightColors.text, built.text.colorOf("\"raw\""))
    assertEquals(NarrationColor, built.text.colorOf("before"))
    assertEquals(NarrationColor, built.text.colorOf("after"))
  }

  @Test
  fun tagColorOverridesThemeAndHighlightWhenContrastReachesThreeToOne() {
    val blocks = walkNativeTree(
      htmlTree(
        """<p><span style="color: #0b5394;">"Blue quote"</span> """ +
          """<span style="color: #fefefe;">too light</span></p>""",
      ),
    )
    val paragraph = assertIs<NativeBlock.TextBlock>(blocks.single())
    val built = buildText(paragraph.inlines)

    assertEquals(Color(0xFF0B5394), built.text.colorOf("\"Blue quote\""))
    assertNull(built.text.colorOf("too light"))
  }

  @Test
  fun blockBackgroundUsesHighContrastFallbackWhenTagColorFailsThreeToOne() {
    val darkGreen = Color(0xFF1B5E20)
    assertEquals(Color.White, resolveBlockTextColor(Color(0xFF1F6A24), darkGreen))
    assertEquals(Color(0xFFF9FAFB), resolveBlockTextColor(Color(0xFFF9FAFB), darkGreen))
    assertEquals(Color.Black, resolveBlockTextColor(null, Color(0xFFF5F5F5)))
  }

  @Test
  fun gfmTaskListParsesReadOnlyCheckboxesInPlaceOfBullets() {
    val blocks = walkNativeTree(tree("- [x] Stamp the pass\n- [ ] Pay the ferryman"))
    val list = assertIs<NativeBlock.ItemList>(blocks.single())

    assertEquals(false, list.ordered)
    assertEquals(2, list.items.size)
    assertEquals(TaskCheckbox.Checked, list.items[0].task)
    assertEquals(TaskCheckbox.Unchecked, list.items[1].task)
  }

  @Test
  fun orderedListHonoursStartTypeAndItemValue() {
    val blocks = walkNativeTree(
      htmlTree("""<ol start="3" type="i"><li>three</li><li value="10">ten</li><li>eleven</li></ol>"""),
    )
    val list = assertIs<NativeBlock.ItemList>(blocks.single())

    assertTrue(list.ordered)
    assertEquals(3, list.start)
    assertEquals(OrderedListType.LowerRoman, list.listType)
    assertEquals(null, list.items[0].markerValue)
    assertEquals(10, list.items[1].markerValue)
    assertEquals(listOf(3, 10, 11), list.itemNumbers())
    assertEquals("iii.", formatOrderedMarker(3, OrderedListType.LowerRoman))
    assertEquals("x.", formatOrderedMarker(10, OrderedListType.LowerRoman))
    assertEquals("XI.", formatOrderedMarker(11, OrderedListType.UpperRoman))
    assertEquals("c.", formatOrderedMarker(3, OrderedListType.LowerAlpha))
    assertEquals("C.", formatOrderedMarker(3, OrderedListType.UpperAlpha))
  }

  @Test
  fun tableWalksCaptionHeadersBodyFooterAndAlignments() {
    val blocks = walkNativeTree(
      htmlTree(
        """
        <table>
          <caption>Schedule</caption>
          <thead><tr><th align="left">Crossing</th><th align="right">Seats</th></tr></thead>
          <tbody><tr><td>Ferry</td><td style="text-align: center;">4</td></tr></tbody>
          <tfoot><tr><td>Total</td><td align="right">4</td></tr></tfoot>
        </table>
        """.trimIndent(),
      ),
    )
    val table = assertIs<NativeBlock.Table>(blocks.single())

    assertTrue(table.caption != null)
    assertEquals(3, table.rows.size)
    assertTrue(table.rows[0].cells[0].header)
    assertEquals(TextAlign.Start, table.rows[0].cells[0].css.textAlign)
    assertEquals(TextAlign.End, table.rows[0].cells[1].css.textAlign)
    assertEquals(TextAlign.Center, table.rows[1].cells[1].css.textAlign)
  }

  @Test
  fun cssAndHandledAttributesParseCleanly() {
    val radius = 8
    val blockCss = parseBlockCss(
      "background-color: #1f2937; color: #f9fafb; padding: 12px 8px; margin: 4px; " +
        "border: 1px solid #4b5563; border-radius: ${radius}px; text-align: center; " +
        "font-weight: bold; font-style: italic; font-size: 0.95em; text-decoration: underline line-through;",
    )
    assertEquals(Color(0xFF1F2937), blockCss.inline.background)
    assertEquals(Color(0xFFF9FAFB), blockCss.inline.color)
    assertEquals(CssEdges(12.dp, 8.dp, 12.dp, 8.dp), blockCss.padding)
    assertEquals(CssEdges(4.dp, 4.dp, 4.dp, 4.dp), blockCss.margin)
    assertEquals(CssBorder(1.dp, Color(0xFF4B5563)), blockCss.border)
    assertEquals(radius.dp, blockCss.borderRadius)
    assertEquals(TextAlign.Center, blockCss.textAlign)
    assertEquals(FontWeight.Bold, blockCss.inline.fontWeight)
    assertEquals(FontStyle.Italic, blockCss.inline.fontStyle)
    assertEquals(0.95f, blockCss.inline.fontSizeFactor)
    assertEquals(true, blockCss.inline.underline)
    assertEquals(true, blockCss.inline.lineThrough)

    val fontBlocks = walkNativeTree(htmlTree("""<p><font color="red" face="Courier New" size="5">Alert</font></p>"""))
    val fontParagraph = assertIs<NativeBlock.TextBlock>(fontBlocks.single())
    val span = assertIs<NativeInline.Span>(fontParagraph.inlines.single())
    assertEquals(Color(0xFFFF0000), span.style.color)
    assertEquals(FontFamily.Monospace, span.style.fontFamily)
    assertEquals(1.5f, span.style.fontSizeFactor)
  }

  @Test
  fun onlyHttpAndHttpsLinksBecomeLinkAnnotations() {
    val blocks = walkNativeTree(
      htmlTree("""<p><a href="https://example.org">Safe</a> and <a href="javascript:alert(1)">Unsafe</a></p>"""),
    )
    val paragraph = assertIs<NativeBlock.TextBlock>(blocks.single())
    val built = buildText(paragraph.inlines)

    val linkAnnotations = built.text.getLinkAnnotations(0, built.text.length)
    assertEquals(1, linkAnnotations.size)
    assertEquals("Safe", built.text.text.substring(linkAnnotations.single().start, linkAnnotations.single().end))
    assertTrue(built.text.text.contains("Unsafe"))
  }

  @Test
  fun unlistedElementsShowAsWritten() {
    val blocks = walkNativeTree(htmlTree("""<p>Before <marquee>scroll</marquee> after</p>"""))
    val paragraph = assertIs<NativeBlock.TextBlock>(blocks.single())
    val built = buildText(paragraph.inlines)

    assertTrue(built.text.text.contains("<marquee>scroll</marquee>"))
    assertEquals(LightColors.textMuted, built.text.colorOf("<marquee>scroll</marquee>"))
    assertNotEquals(LightColors.text, LightColors.textMuted)
  }
}
