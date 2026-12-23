package dev.marzahn.gloriana.ui.rendering.web.document

import androidx.compose.animation.core.spring
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.LookFonts
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.lookType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val LARGE_TEXT_SP_TO_DP = 1.5f
private const val SUMMARY = ":where(summary)"
private const val OPEN_SUMMARY = ":where(details[open] > summary)"
private const val CLOSED_LAYER = "::before"
private const val OPEN_LAYER = "::after"
private const val CHEVRON_LAYERS = "$SUMMARY$CLOSED_LAYER,$SUMMARY$OPEN_LAYER"
private const val HOVERING_POINTER = "@media (hover:hover) "

class SectionStylesheetTest {
  private val look = SectionLook(
    surfaceArgb = 0xFFF1EBE4.toInt(),
    hoverArgb = 0xFFE8E0D7.toInt(),
    mutedArgb = 0x99574E47.toInt(),
    summary = CssType(sizePx = 15f, linePx = 24f),
    detail = CssType(sizePx = 14f * 1.15f, linePx = 22f * 1.15f),
  )
  private val css = SectionStylesheet.css(look)

  private fun rules(): List<Pair<String, String>> = css.split('}')
    .filter { it.isNotBlank() }
    .map { it.substringBeforeLast('{').replace("{", " ") to it.substringAfterLast('{') }

  @Test
  fun `every section rule has zero specificity so a message's own details CSS wins`() {
    val selectors = rules().map { it.first.removePrefix(HOVERING_POINTER) }.filterNot { it == "@font-face" }

    assertTrue(selectors.isNotEmpty())
    selectors.forEach { selector -> assertTrue(selector.startsWith(":where("), selector) }
  }

  @Test
  fun `the card takes the app surface and the summary row the hover fill and muted chevron`() {
    val bySelector = rules().toMap()

    assertTrue("background:rgb(241,235,228)" in bySelector.getValue(":where(details)"))
    assertEquals("background:rgb(232,224,215);", bySelector.getValue(":where(summary:active,summary:focus-visible)"))
    assertEquals("background:rgb(232,224,215);", bySelector.getValue("$HOVERING_POINTER:where(summary:hover)"))
    assertTrue("background:rgba(87,78,71,0.60)" in bySelector.getValue(CHEVRON_LAYERS))
  }

  @Test
  fun `the summary row is tall enough to touch`() {
    val rowHeight = rules().toMap().getValue(SUMMARY).substringAfter("min-height:").substringBefore("px").toFloat()

    assertTrue(rowHeight >= PlatformMinimumTouchTarget.value, "the summary row is $rowHeight px tall")
  }

  @Test
  fun `a tapped summary shows only the hover fill, never the browser tap highlight`() {
    val bySelector = rules().toMap()

    assertTrue("-webkit-tap-highlight-color:transparent" in bySelector.getValue(SUMMARY))
  }

  @Test
  fun `summary and open text use Literata at the app sizes scaled by the font scale`() {
    val bySelector = rules().toMap()

    assertTrue("font-family:Literata,serif;font-size:15px;line-height:24px;" in bySelector.getValue(":where(summary)"))
    assertTrue(
      "font-family:Literata,serif;font-size:16.1px;line-height:25.3px;" in bySelector.getValue(":where(details)"),
    )
    WebFont.entries.forEach { font -> assertTrue("src:url(\"${font.url}\")" in css, font.name) }
  }

  @Test
  fun `section sizes and line heights convert sp through the density, not a linear font scale`() {
    val density = object : Density {
      override val density: Float = 2.5f
      override val fontScale: Float = 2f

      override fun TextUnit.toDp(): Dp = (value * LARGE_TEXT_SP_TO_DP).dp
    }
    val style = TextStyle(fontSize = 14.sp, lineHeight = 22.sp)

    val type = CssType.of(style, density)

    assertEquals(14f * LARGE_TEXT_SP_TO_DP, type.sizePx, 0.001f)
    assertEquals(22f * LARGE_TEXT_SP_TO_DP, type.linePx, 0.001f)
  }

  @Test
  fun `the section look at a large text scale grows summary and detail by that scale`() {
    val density = Density(density = 2f, fontScale = 2f)
    val type = lookType(LookFonts(FontFamily.Serif, FontFamily.SansSerif, FontFamily.Monospace), WidthClass.of(400.dp))

    val large = SectionLook.of(LightLookColors, type, density)
    val normal = SectionLook.of(LightLookColors, type, Density(density = 2f, fontScale = 1f))

    assertEquals(normal.summary.sizePx * 2f, large.summary.sizePx, 0.001f)
    assertEquals(normal.summary.linePx * 2f, large.summary.linePx, 0.001f)
    assertEquals(normal.detail.sizePx * 2f, large.detail.sizePx, 0.001f)
    assertEquals(normal.detail.linePx * 2f, large.detail.linePx, 0.001f)
  }

  @Test
  fun `section lists use the native bullet glyph and muted markers without overriding message list styles`() {
    val bySelector = rules().toMap()

    assertEquals("list-style-type:\"• \";", bySelector.getValue(":where(details ul)"))
    assertEquals("list-style-type:decimal;", bySelector.getValue(":where(details ol)"))
    assertEquals("color:rgba(87,78,71,0.60);", bySelector.getValue(":where(details li)::marker"))
  }

  @Test
  fun `the section look itself opens and closes instantly, as a snapshot never moves`() {
    assertFalse("transition" in css)
    assertFalse("details-content" in css)
  }

  @Test
  fun `section motion grows and fades the content by the spatial and effects springs, fading out last on close`() {
    val motion = SectionMotion(
      spatial = CssEasing(durationMs = 500, stops = listOf(0f, 1.05f, 1f)),
      effects = CssEasing(durationMs = 150, stops = listOf(0f, 1f)),
    )
    val motionCss = SectionStylesheet.motionCss(motion)
    assertTrue(motionCss.startsWith(":where("))
    val bySelector = motionCss.split('}')
      .filter { it.isNotBlank() }
      .associate { it.substringBefore('{') to it.substringAfter('{') }

    val content = bySelector.getValue(":where(details)::details-content")
    assertTrue("block-size:0;" in content)
    assertTrue("block-size 500ms linear(0,1.05,1)" in content)
    assertTrue("opacity 150ms linear(0,1) 350ms" in content)
    assertTrue("content-visibility 500ms linear(0,1.05,1) allow-discrete" in content)
    assertEquals(
      "block-size:auto;opacity:1;transition-delay:0s;",
      bySelector.getValue(":where(details[open])::details-content"),
    )
    assertEquals("transition:opacity 150ms linear(0,1);", bySelector.getValue(CHEVRON_LAYERS))
  }

  @Test
  fun `a spring easing runs from rest to its target over the time it takes to settle`() {
    val easing = CssEasing.of(spring(dampingRatio = 0.8f, stiffness = 380f))

    assertEquals(0f, easing.stops.first())
    assertEquals(1f, easing.stops.last(), 0.01f)
    assertTrue(easing.stops.any { it > 1f })
    assertTrue(easing.durationMs in 200L..2000L, "${easing.durationMs}")
  }

  @Test
  fun `the chevron shows the right-pointing layer when closed and the down-pointing layer when open`() {
    val bySelector = rules().toMap()
    val closedLayer = bySelector.getValue("$SUMMARY$CLOSED_LAYER")
    val openLayer = bySelector.getValue("$SUMMARY$OPEN_LAYER")

    assertTrue("M504-480" in closedLayer)
    assertFalse("opacity" in closedLayer)
    assertTrue("M480-345" in openLayer)
    assertTrue("opacity:0;" in openLayer)
    assertEquals("opacity:0;", bySelector.getValue("$OPEN_SUMMARY$CLOSED_LAYER"))
    assertEquals("opacity:1;", bySelector.getValue("$OPEN_SUMMARY$OPEN_LAYER"))
  }
}
