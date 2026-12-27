package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.ui.characters.fields.CssColor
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
private val DialogueColor = Color(0xFF9E1F58)
private val NarrationColor = Color(0xFF5A524C)
private val MessageStyle = TextStyle(fontSize = 16.sp)
private val TestHighlights = Highlights(dialogue = DialogueColor, narration = NarrationColor)

class NativeTreeAndHighlightsTest {
  private fun tree(markdown: String): RenderTree =
    assertIs<RenderTreeResult.Parsed>(RenderTree.parseMarkdown(markdown)).tree

  private fun htmlTree(html: String): RenderTree =
    assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html)).tree

  private fun buildText(inlines: List<NativeInline>): BuiltNativeText = buildNativeText(
    inlines = inlines,
    config = NativeTextConfig(
      colors = LightColors,
      paint = TextPaint(LightColors.text, LightColors.raised),
      messageFontSize = MessageStyle.fontSize,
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
    assertEquals(LightColors.text, built.text.colorOf("too light"))
  }

  @Test
  fun blockBackgroundUsesHighContrastFallbackWhenTagColorFailsThreeToOne() {
    fun drawn(style: String) = TextPaint(LightColors.text, LightColors.raised).inside(parseBlockCss(style).inline).drawn
    assertEquals(Color.White, drawn("background-color: #1b5e20; color: #1f6a24"))
    assertEquals(Color(0xFFF9FAFB), drawn("background-color: #1b5e20; color: #f9fafb"))
    assertEquals(LightColors.text, drawn("background-color: #f5f5f5"))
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
    assertEquals(TextAlign.Start, table.rows[0].cells[0].css.inline.textAlign)
    assertEquals(TextAlign.End, table.rows[0].cells[1].css.inline.textAlign)
    assertEquals(TextAlign.Center, table.rows[1].cells[1].css.inline.textAlign)
  }

  @Test
  fun cssAndHandledAttributesParseCleanly() {
    val radius = 8
    val blockCss = parseBlockCss(
      "background-color: #1f2937; color: #f9fafb; padding: 12px 8px; margin: 4px; " +
        "border: 1px solid #4b5563; border-radius: ${radius}px; text-align: center; " +
        "font-weight: bold; font-style: italic; font-size: 0.95em; text-decoration: underline line-through;",
    )
    assertEquals(CssColor.Fixed(Color(0xFF1F2937)), blockCss.inline.background)
    assertEquals(TextColor.Written(CssColor.Fixed(Color(0xFFF9FAFB))), blockCss.inline.color)
    assertEquals(CssEdges(12.dp, 8.dp, 12.dp, 8.dp), blockCss.padding)
    assertEquals(CssEdges(4.dp, 4.dp, 4.dp, 4.dp), blockCss.margin)
    assertEquals(CssBorder(1.dp, Color(0xFF4B5563)), blockCss.border)
    assertEquals(radius.dp, blockCss.borderRadius)
    assertEquals(TextAlign.Center, blockCss.inline.textAlign)
    assertEquals(FontWeight.Bold, blockCss.inline.fontWeight)
    assertEquals(FontStyle.Italic, blockCss.inline.fontStyle)
    assertEquals(0.95f, blockCss.inline.fontSize?.factor)
    val bothLines = TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
    assertEquals(bothLines, blockCss.inline.textDecoration)

    val fontBlocks = walkNativeTree(htmlTree("""<p><font color="red" face="Courier New" size="5">Alert</font></p>"""))
    val fontParagraph = assertIs<NativeBlock.TextBlock>(fontBlocks.single())
    val span = assertIs<NativeInline.Span>(fontParagraph.inlines.single())
    assertEquals(TextColor.Written(CssColor.Fixed(Color.Red)), span.style.css.color)
    assertEquals(FontFamily.Monospace, span.style.fontFamily)
    assertEquals(1.5f, span.style.css.fontSize?.factor)
  }

  private fun inlineStyleOf(html: String): SpanStyle {
    val paragraph = assertIs<NativeBlock.TextBlock>(walkNativeTree(htmlTree("<p>$html</p>")).single())
    return buildText(paragraph.inlines).text.spanStyles.map { it.item }.reduce(SpanStyle::merge)
  }

  @Test
  fun aStyleSetToInheritReplacesTheOneItsTagBrings() {
    val parentSize = inlineStyleOf("""<span style="font-size: 100%">x</span>""").fontSize
    listOf("inherit", "unset").forEach { keyword ->
      assertEquals(parentSize, inlineStyleOf("""<small style="font-size: $keyword">x</small>""").fontSize)
      assertNull(inlineStyleOf("""<b style="font-weight: $keyword">x</b>""").fontWeight)
      assertNull(inlineStyleOf("""<cite style="font-style: $keyword">x</cite>""").fontStyle)
    }
    assertNull(inlineStyleOf("""<u style="text-decoration: inherit">x</u>""").textDecoration)
  }

  @Test
  fun aFontSizeSetToInitialIsTheMessagesInsideALargerText() {
    val nested = """<span style="font-size: 2em"><small style="font-size: initial">x</small></span>"""
    assertEquals(MessageStyle.fontSize, inlineStyleOf(nested).fontSize)
  }

  @Test
  fun aHeadingTakesTheSizeItsKeywordNames() {
    val heading = TextStyle(fontSize = 22.sp)
    val container = TextStyle(fontSize = 32.sp)
    val sizes = listOf("inherit", "unset", "initial", "50%").associateWith { value ->
      val css = parseBlockCss("font-size: $value").inline
      heading.startingFontSize(css, MessageStyle.fontSize, parent = container).styledBy(css).fontSize
    }
    assertEquals(mapOf("inherit" to 32.sp, "unset" to 32.sp, "initial" to 16.sp, "50%" to 11.sp), sizes)
  }

  @Test
  fun theLastTextDecorationReplacesTheOnesBeforeIt() {
    val lines = listOf(
      """<u style="text-decoration: line-through">x</u>""",
      """<span style="text-decoration: underline; text-decoration: line-through">x</span>""",
    )
    lines.forEach { assertEquals(TextDecoration.LineThrough, inlineStyleOf(it).textDecoration, it) }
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
