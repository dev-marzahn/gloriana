package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.ui.picker.PickerRowFrame
import dev.marzahn.gloriana.ui.testing.assertColorNear
import dev.marzahn.gloriana.ui.testing.channelDistance
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.testing.pixelsMatch
import dev.marzahn.gloriana.ui.theme.FocusRingCenterOffset
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ROW_TAG = "row"
private const val HIGHLIGHT_MILLIS = 2_000
private const val LINE_FADE_MILLIS = 1_000
private const val FRAME_MILLIS = 16L
private const val VISIBLE_CHANGE = 0.01f

@OptIn(ExperimentalTestApi::class)
@HeavyScreenshot
class ListRowTest {
  @Test
  fun `each live change highlights a row once and leaves its selection`() {
    val fills = fillsAround(reducedMotion = false, selected = true)
    assertEquals(0, fills.atFirstShow.risesFrom(LightLookColors.accentSoft))
    assertEquals(1, fills.afterChange.risesFrom(LightLookColors.accentSoft))
    assertColorNear(LightLookColors.accentSoft, fills.afterChange.last(), "the selected fill comes back")
  }

  @Test
  fun `a live change leaves a row still under reduced motion`() {
    val fills = fillsAround(reducedMotion = true, selected = false)
    assertEquals(0, fills.afterChange.risesFrom(LightLookColors.canvas))
  }

  @Test
  fun `the next row leaves the focus outline whole`() = assertOutlineWhole {
    Row(Modifier.testTag(ROW_TAG))
    Row()
  }

  @Test
  fun `the current row of a picker leaves the focus outline above it whole`() = assertOutlineWhole {
    PickerRowFrame(current = false, onClick = {}, Modifier.testTag(ROW_TAG).width(240.dp)) {}
    PickerRowFrame(current = true, onClick = {}, Modifier.width(240.dp)) {}
  }

  private fun assertOutlineWhole(rows: @Composable () -> Unit) = runComposeUiTest {
    setContent {
      Theme(reducedMotion = true) {
        Column(Modifier.background(GlorianaTheme.colors.canvas).padding(16.dp)) { rows() }
      }
    }
    onNodeWithTag(ROW_TAG).requestFocus()
    waitForIdle()
    val row = onNodeWithTag(ROW_TAG).fetchSemanticsNode().boundsInRoot
    val underRow = Offset(row.center.x, row.bottom + with(density) { FocusRingCenterOffset.toPx() })
    assertColorNear(LightLookColors.accent, colorAt(underRow), "the outline over the next row")
  }

  @Test
  fun `a changed line shows whole in the next frame`() {
    val short = RowLine.Plain("Hi")
    val long = RowLine.Plain("A much longer line")
    val changes = listOf(short to long, long to short, RowLine.Running("9 of 10") to RowLine.Running("10 of 10"))
    for ((before, after) in changes) {
      val frames = framesAfterLineChange(before, after)
      assertTrue(pixelsMatch(frames.first(), frames.last()), "$before to $after")
    }
  }

  @Test
  fun `a line fades in when its work starts and out when it ends`() {
    val idle = RowLine.Plain(" ")
    val running = RowLine.Running("Importing")
    val starting = framesAfterLineChange(idle, running)
    val ending = framesAfterLineChange(running, idle)
    val dot = starting.last().pointNear(LightLookColors.accentText)
    for (frames in listOf(starting, ending)) {
      assertTrue(
        frames.any { !it[dot].near(LightLookColors.canvas) && !it[dot].near(LightLookColors.accentText) },
        "the dot is part faded in some frame",
      )
    }
    assertColorNear(LightLookColors.canvas, ending.last()[dot], "after the work ends")
  }

  private fun framesAfterLineChange(before: RowLine, after: RowLine): List<PixelMap> {
    lateinit var frames: List<PixelMap>
    runComposeUiTest {
      mainClock.autoAdvance = false
      var line by mutableStateOf(before)
      setContent {
        Theme(reducedMotion = false) {
          Box(Modifier.background(GlorianaTheme.colors.canvas)) { Row(line = line) }
        }
      }
      mainClock.advanceTimeBy(FRAME_MILLIS)
      line = after
      frames = List(LINE_FADE_MILLIS / FRAME_MILLIS.toInt()) {
        mainClock.advanceTimeBy(FRAME_MILLIS)
        onRoot().captureToImage().toPixelMap()
      }
    }
    return frames
  }

  private operator fun PixelMap.get(point: IntOffset): Color = this[point.x, point.y]

  private fun PixelMap.pointNear(color: Color): IntOffset =
    (0 until width).flatMap { x -> (0 until height).map { y -> IntOffset(x, y) } }.first { this[it].near(color) }

  private class Fills(val atFirstShow: List<Color>, val afterChange: List<Color>)

  private fun fillsAround(reducedMotion: Boolean, selected: Boolean): Fills {
    lateinit var fills: Fills
    runComposeUiTest {
      mainClock.autoAdvance = false
      var liveChanges by mutableIntStateOf(3)
      val selection = if (selected) RowSelection.Selected else RowSelection.Unselected
      setContent {
        Theme(reducedMotion) {
          Box(Modifier.background(GlorianaTheme.colors.canvas)) {
            Row(Modifier.testTag(ROW_TAG), selection, liveChanges)
          }
        }
      }
      mainClock.advanceTimeBy(FRAME_MILLIS)
      val atFirstShow = fillFrames()
      liveChanges++
      fills = Fills(atFirstShow, fillFrames())
      if (selected) onNodeWithTag(ROW_TAG).assertIsSelected()
    }
    return fills
  }

  private fun ComposeUiTest.fillFrames(): List<Color> = List(HIGHLIGHT_MILLIS / FRAME_MILLIS.toInt()) {
    mainClock.advanceTimeBy(FRAME_MILLIS)
    val row = onNodeWithTag(ROW_TAG).fetchSemanticsNode().boundsInRoot
    colorAt(Offset(row.right - row.height / 2, row.center.y))
  }

  private fun List<Color>.risesFrom(resting: Color): Int =
    map { channelDistance(it, resting) > VISIBLE_CHANGE }.zipWithNext().count { (before, after) -> !before && after }

  private fun ComposeUiTest.colorAt(point: Offset): Color =
    onRoot().captureToImage().toPixelMap()[point.x.toInt(), point.y.toInt()]

  @Composable
  @NonRestartableComposable
  private fun Theme(reducedMotion: Boolean, content: @Composable () -> Unit) =
    GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = reducedMotion, content = content)

  @Composable
  private fun Row(
    modifier: Modifier = Modifier,
    selection: RowSelection = RowSelection.NotSelectable,
    liveChanges: Int = 0,
    line: RowLine? = null,
  ) = ListRow(
    name = AnnotatedString("Row"),
    line = line,
    onClick = {},
    avatar = { Box(Modifier.size(24.dp)) },
    modifier = modifier.width(240.dp),
    selection = selection,
    liveChanges = liveChanges,
  )
}
