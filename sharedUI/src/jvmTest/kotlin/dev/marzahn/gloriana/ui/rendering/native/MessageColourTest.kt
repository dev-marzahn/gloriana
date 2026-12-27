package dev.marzahn.gloriana.ui.rendering.native

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.pipeline.TierClassifier
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.testing.GRAPHIC_CONTRAST
import dev.marzahn.gloriana.ui.testing.SentinelMono
import dev.marzahn.gloriana.ui.testing.assertContrast
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.Highlights
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.LookColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private val Dialogue = Color(0xFF9E1F58)
private val Narration = Color(0xFF5A524C)

class MessageColourTest {
  private fun treeOf(html: String): RenderTree = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html)).tree

  private fun build(html: String, colors: LookColors = LightLookColors): BuiltNativeText {
    val block = assertIs<NativeBlock.TextBlock>(walkNativeTree(treeOf("<p>$html</p>")).single())
    return buildNativeText(
      inlines = block.inlines,
      config = NativeTextConfig(
        colors = colors,
        paint = TextPaint(colors.text, colors.raised),
        messageFontSize = 16.sp,
        highlights = Highlights(dialogue = Dialogue, narration = Narration),
        opensInBrowser = "Opens in browser",
        taskDone = "Done",
        taskNotDone = "Not done",
        onLinkClick = {},
        mono = SentinelMono,
      ),
    )
  }

  private fun BuiltNativeText.lookOf(part: String): SpanStyle {
    val start = text.text.indexOf(part)
    return text.spanStyles
      .filter { it.start <= start && start + part.length <= it.end }
      .fold(SpanStyle()) { look, span -> look.merge(span.item) }
  }

  private fun paint(colors: LookColors, vararg styles: String): TextPaint =
    styles.fold(TextPaint(colors.text, colors.raised)) { paint, style -> paint.inside(parseBlockCss(style).inline) }

  @Test
  fun `text on a faint white layer keeps its light colour in a dark bubble`() {
    val glass = paint(DarkLookColors, "background-color: rgba(255,255,255,0.05); color: white")
    assertEquals(Color.White, glass.drawn)
    assertEquals(Color.White.copy(alpha = 0.05f), glass.fill)
  }

  @Test
  fun `layers mix from the outside in before the text is judged`() {
    val black = "background-color: rgba(0,0,0,0.6)"
    assertEquals(LightLookColors.text, paint(LightLookColors, "background-color: rgba(0,0,0,0.1)").drawn)
    assertEquals(Color.White, paint(LightLookColors, black, black).drawn)
  }

  @Test
  fun `a text colour too see-through to read falls back to the colour around it`() {
    val around = Color(0xFF7F1D1D)
    val nested = paint(LightLookColors, "color: #7f1d1d", "color: rgba(127,29,29,0.2)")
    assertEquals(around, nested.drawn)
    val readable = paint(LightLookColors, "color: rgba(0,0,0,0.7)")
    assertEquals(Color.Black.copy(alpha = 0.7f), readable.drawn)
  }

  @Test
  fun `initial takes the message's colour away inside a coloured box`() {
    assertEquals(LightLookColors.text, paint(LightLookColors, "color: #7f1d1d", "color: initial").drawn)
  }

  @Test
  fun `a coloured span inside a coloured span keeps its own colour`() {
    val built = build("""<span style="color: #7f1d1d">outer <span style="color: #1e3a8a">inner</span> end</span>""")
    val drawn = listOf("outer", "inner", "end").map { built.lookOf(it).color }
    assertEquals(listOf(Color(0xFF7F1D1D), Color(0xFF1E3A8A), Color(0xFF7F1D1D)), drawn)
  }

  @Test
  fun `a see-through span shows the span behind it`() {
    val built = build(
      """<span style="background-color: #1e3a8a">a<span style="background-color: rgba(255,0,0,0.5)">b</span></span>""",
    )
    val mixed = Color.Red.copy(alpha = 0.5f).compositeOver(Color(0xFF1E3A8A))
    assertEquals(mixed, built.lookOf("b").background)
  }

  @Test
  fun `a mark set to initial has no fill`() {
    val built = build("""<mark style="background-color: initial">x</mark>""")
    assertEquals(Color.Unspecified, built.lookOf("x").background)
  }

  @Test
  fun `code inside a coloured span is readable on the fill drawn behind it`() {
    listOf(LightLookColors, DarkLookColors).forEach { colors ->
      listOf("background-color: #1e3a8a; color: white", "background-color: #fef9c3; color: black").forEach { style ->
        val code = build("""<span style="$style">AA<b><code>MM</code></b></span>""", colors).lookOf("MM")
        assertEquals(colors.surface2, code.background, style)
        assertContrast(style, code.color, code.background, GRAPHIC_CONTRAST)
      }
    }
  }

  @Test
  fun `code outside a coloured span keeps its rounded box`() {
    val built = build("""<span style="background-color: #1e3a8a">AA</span> <code>MM</code>""")
    assertEquals(Color.Unspecified, built.lookOf("MM").background)
  }

  @Test
  fun `dialogue keeps its colour on a message's background and loses it to a message's colour`() {
    val onBackground = build("""<span style="background-color: #fff7ed">"Stay."</span>""")
    assertEquals(Dialogue, onBackground.lookOf("\"Stay.\"").color)
    val coloured = build("""<span style="color: blue">"Stay."</span>""")
    assertEquals(Color.Blue, coloured.lookOf("\"Stay.\"").color)
  }

  @Test
  fun `a link's icon stays readable on a message's background`() {
    val built = build("""<span style="background-color: #595959"><a href="https://example.org">Map</a></span>""")
    assertEquals(TintedIcon(InlineIcon.Link, Color.White), built.icons.single())
  }

  @Test
  fun `colours stay in the native tier unless the drawing can't read them`() {
    val tiers = mapOf(
      "color: rgb(10 20 30 / 50%)" to Tier.Native,
      "background-color: hsla(200, 50%, 50%, 0.2)" to Tier.Native,
      "background-color: color-mix(in srgb, red 20%, transparent)" to Tier.Native,
      "color: currentColor" to Tier.Native,
      "color: transparent" to Tier.Native,
      "border: 1px solid color-mix(in srgb, red, blue)" to Tier.Native,
      "border: 1px solid color-mix(in srgb, currentColor, blue)" to Tier.Web,
      "background-color: oklch(60% 0.2 30)" to Tier.Web,
      "background-color: unset" to Tier.Native,
      "background-color: inherit" to Tier.Web,
    )
    assertEquals(tiers, tiers.mapValues { (style, _) -> TierClassifier.classify(treeOf("<p style=\"$style\">x</p>")) })
  }
}
