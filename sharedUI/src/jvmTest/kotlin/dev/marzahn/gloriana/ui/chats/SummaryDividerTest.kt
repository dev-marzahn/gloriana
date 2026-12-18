package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SummaryDividerTest {
  @Test
  fun rulesAreCentredOnTheLabelRowNotOnTheLabelAndCountdown() {
    listOf(false, true).forEach { dark ->
      runComposeUiTest {
        setContent {
          GlorianaTheme(dark = dark, widthClass = WidthClass.Compact) {
            Box(Modifier.width(400.dp).background(GlorianaTheme.colors.canvas)) {
              SummaryDivider(SummaryCountdownState.Counting(messagesUntilCut = 5, tokensUntilCut = null), {})
            }
          }
        }

        val pixels = onRoot().captureToImage().toPixelMap()
        val ruleRows = inkRows(pixels, 0 until 4)
        val inkBands = bands(inkRows(pixels, gapBetweenRules(pixels, ruleRows.first())))
        val label = inkBands.first()
        val ruleCentre = (ruleRows.first() + ruleRows.last()) / 2f
        val labelCentre = (label.first + label.last) / 2f

        assertTrue(inkBands.size >= 2, "label and countdown, got bands $inkBands")
        assertTrue(
          abs(ruleCentre - labelCentre) <= with(density) { 1.dp.toPx() },
          "dark=$dark: rule centre $ruleCentre, label ink centre $labelCentre",
        )
      }
    }
  }
}

private fun inkRows(pixels: PixelMap, columns: IntRange): List<Int> {
  val background = pixels[pixels.width - 1, 0]
  return (0 until pixels.height).filter { y -> columns.any { x -> pixels[x, y] != background } }
}

private fun gapBetweenRules(pixels: PixelMap, ruleRow: Int): IntRange {
  val rule = pixels[0, ruleRow]
  val gap = (0 until pixels.width).filter { x -> pixels[x, ruleRow] != rule }
  return gap.first()..gap.last()
}

private fun bands(rows: List<Int>): List<IntRange> = rows.fold(emptyList()) { found, row ->
  val last = found.lastOrNull()
  if (last != null && row == last.last + 1) found.dropLast(1) + listOf(last.first..row) else found + listOf(row..row)
}
