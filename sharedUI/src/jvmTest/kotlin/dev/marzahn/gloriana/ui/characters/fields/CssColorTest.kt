package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val Around = Color(0xFF102030)

class CssColorTest {
  private fun argbOf(value: String): String? =
    parseCssColor(value)?.resolve(Around)?.toArgb()?.toHexString()

  @Test
  fun `every spelling gives the colour a browser gives`() {
    val browser = mapOf(
      "#f80" to "ffff8800",
      "#F808" to "88ff8800",
      "#ff8800" to "ffff8800",
      "#ff880080" to "80ff8800",
      "rgb(255, 136, 0)" to "ffff8800",
      "rgb(255 136 0)" to "ffff8800",
      "rgb(100%, 0%, 0%)" to "ffff0000",
      "rgb(300, -5, 0)" to "ffff0000",
      "RGBA(255,255,255,0.05)" to "0dffffff",
      "rgba(255,255,255,.2)" to "33ffffff",
      "rgb(0 0 0 / 40%)" to "66000000",
      "rgb(none 0 255)" to "ff0000ff",
      "hsl(120, 50%, 50%)" to "ff40bf40",
      "hsl(-240deg 50% 50%)" to "ff40bf40",
      "hsla(0.5turn 100% 50% / 0.2)" to "3300ffff",
      "transparent" to "00000000",
      "currentColor" to "ff102030",
      "RebeccaPurple" to "ff663399",
      "lightgoldenrodyellow" to "fffafad2",
      "color-mix(in srgb, red, blue)" to "ff800080",
      "color-mix(in srgb, red 25%, blue)" to "ff4000bf",
      "color-mix(in srgb, rgb(255, 0, 0) 20%, transparent)" to "33ff0000",
      "color-mix(in srgb, red 20%, blue 20%)" to "66800080",
      "color-mix(in srgb, currentColor 50%, transparent)" to "80102030",
      "color-mix(in srgb, color-mix(in srgb, rgb(0, 128, 64), black), black)" to "ff002010",
    )
    assertEquals(browser, browser.mapValues { (value, _) -> argbOf(value) })
  }

  @Test
  fun `a value the drawing can't read is no colour`() {
    listOf(
      "nocolour",
      "#12345",
      "#ggg",
      "rgb(1, 2)",
      "rgb(1 2 3 4)",
      "rgb(1, 2, 3, 4, 5)",
      "rgb(1 / 2 / 3 / 4)",
      "rgb(1 2 3 / 4 / 5)",
      "rgb(10%, 20, 30)",
      "rgb(none, 0, 255)",
      "hsl(10px 5% 5%)",
      "hsl(120, 50, 50)",
      "color-mix(in srgb, 20% red 30%, blue)",
      "color-mix(in oklch, red, blue)",
      "color-mix(in srgb, red)",
      "color-mix(in srgb, red 0%, blue 0%)",
      "oklch(60% 0.2 30)",
    ).forEach { assertNull(parseCssColor(it), it) }
  }
}
