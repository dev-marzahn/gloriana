package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.LetterPicture
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_error_20
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.testing.touchBounds
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val MORE = "More"
private const val TIME = "14:05"
private const val CHANGING_ROW = "changing"
private const val STATUS_CHANGE_FRAMES = 60
private const val LETTER_TOLERANCE = 0.5f
private const val PIXELS_PER_DP = 4f
private const val ANTIALIASED = 0.3f

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ListRowLayoutTest {
  @Test
  fun `a row in a list pane is as high with a more button, and with any status`() = runComposeUiTest {
    val running = RowLine.Running("Writing a reply")
    val failed = RowLine.Flagged(Res.drawable.ic_error_20, "Reply failed", LineTone.Danger)
    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        Column {
          PaneRow("plain")
          PaneRow("with more") { MoreButton() }
          PaneRow("running", running)
          PaneRow("failed", failed)
          PaneRow("failed with more", failed) { MoreButton() }
        }
      }
    }
    assertEquals(heightOf("plain"), heightOf("with more"))
    assertEquals(heightOf("running"), heightOf("failed"))
    assertEquals(heightOf("running"), heightOf("failed with more"))
  }

  @Test
  fun `a row grows and shrinks through the heights between when a reply starts and ends`() {
    val running = RowLine.Running("Writing a reply")
    for (widthClass in listOf(WidthClass.Compact, WidthClass.Expanded)) {
      for ((before, after) in listOf(null to running, running to null)) {
        val heights = heightsWhileStatusChanges(widthClass, before, after)
        val (lower, higher) = listOf(heights.first(), heights.last()).sorted()
        assertTrue(heights.any { it > lower && it < higher }, "$widthClass, $before to $after: $heights")
      }
    }
  }

  @Test
  fun `a more button's icon ends where a time ends`() {
    for (widthClass in listOf(WidthClass.Compact, WidthClass.Expanded)) {
      for (direction in LayoutDirection.entries) assertMoreEndsWithTime(widthClass, direction)
    }
  }

  @Test
  fun `a tap at the outer edge of a phone row's more button reaches the button`() = runComposeUiTest {
    var opened = 0
    var rowClicks = 0
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Box(Modifier.fillMaxSize().padding(8.dp)) {
          Row(onClick = { rowClicks++ }) {
            GlorianaIconButton(Res.drawable.ic_error_20, MORE, { opened++ })
          }
        }
      }
    }
    val target = onNodeWithContentDescription(MORE).touchBounds()
    assertTrue(target.width >= PlatformMinimumTouchTarget && target.height >= PlatformMinimumTouchTarget)
    onRoot().performTouchInput {
      click(Offset(target.right.toPx() - 1, (target.top + target.height / 2).toPx()))
    }
    waitForIdle()
    assertEquals(1 to 0, opened to rowClicks)
  }

  @Test
  fun `the letter is centred in an avatar of every size and in a picture`() {
    for (size in AvatarSize.entries) {
      assertLetterCentred("$size") { modifier -> Avatar(Uuid.NIL, "Hana", size, modifier) }
    }
    assertLetterCentred("picture") { modifier -> LetterPicture(Uuid.NIL, "Hana", modifier.size(96.dp)) }
  }

  private val WidthClass.rowDensity: ListDensity
    get() = if (this == WidthClass.Expanded) ListDensity.Pane else ListDensity.Screen

  private fun heightsWhileStatusChanges(widthClass: WidthClass, before: RowLine?, after: RowLine?): List<Dp> {
    lateinit var heights: List<Dp>
    runComposeUiTest {
      mainClock.autoAdvance = false
      var status by mutableStateOf(before)
      setContent {
        GlorianaTheme(widthClass, reducedMotion = false) {
          Row(Modifier.testTag(CHANGING_ROW), widthClass.rowDensity, status = status)
        }
      }
      mainClock.advanceTimeByFrame()
      val atRest = heightOf(CHANGING_ROW)
      status = after
      heights = listOf(atRest) + List(STATUS_CHANGE_FRAMES) {
        mainClock.advanceTimeByFrame()
        heightOf(CHANGING_ROW)
      }
    }
    return heights
  }

  private fun assertMoreEndsWithTime(widthClass: WidthClass, direction: LayoutDirection) = runComposeUiTest {
    val density = widthClass.rowDensity
    setContent {
      CompositionLocalProvider(LocalLayoutDirection provides direction) {
        GlorianaTheme(widthClass) {
          Column(Modifier.padding(8.dp)) {
            Row(density = density, time = TIME)
            Row(density = density) { MoreButton() }
          }
        }
      }
    }
    val time = onNodeWithText(TIME, useUnmergedTree = true).getBoundsInRoot()
    val icon = onNodeWithContentDescription(MORE, useUnmergedTree = true).getBoundsInRoot()
    val (timeEnd, iconEnd) =
      if (direction == LayoutDirection.Ltr) time.right to icon.right else time.left to icon.left
    assertOn(timeEnd, iconEnd, "$widthClass, $direction: the icon's end")
  }

  private fun assertLetterCentred(what: String, picture: @Composable (Modifier) -> Unit) = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalDensity provides Density(PIXELS_PER_DP)) {
        GlorianaTheme(WidthClass.Compact, dark = false, reducedMotion = true) {
          picture(Modifier.testTag(what).background(Color.Black))
        }
      }
    }
    val pixels = onNodeWithTag(what).captureToImage().toPixelMap()
    val inked = (0 until pixels.height).filter { y ->
      (0 until pixels.width).any { x -> pixels[x, y].near(LightLookColors.onAvatar, ANTIALIASED) }
    }
    val offCentre = ((inked.first() + inked.last() + 1) - pixels.height) / 2f / PIXELS_PER_DP
    assertTrue(abs(offCentre) <= LETTER_TOLERANCE, "$what: the letter is $offCentre dp below the centre")
  }

  private fun ComposeUiTest.heightOf(tag: String): Dp = onNodeWithTag(tag).getBoundsInRoot().height

  @Composable
  private fun MoreButton() = GlorianaMoreMenu(MORE, emptyList())

  @Composable
  private fun PaneRow(tag: String, status: RowLine? = null, trailing: (@Composable () -> Unit)? = null) =
    Row(Modifier.testTag(tag), ListDensity.Pane, status = status, trailing = trailing)

  @Composable
  private fun Row(
    modifier: Modifier = Modifier,
    density: ListDensity = ListDensity.Screen,
    time: String? = null,
    status: RowLine? = null,
    onClick: () -> Unit = {},
    trailing: (@Composable () -> Unit)? = null,
  ) = ListRow(
    name = "Hana",
    line = RowLine.Plain("Watches the bay"),
    onClick = onClick,
    avatar = { RowTile(Res.drawable.ic_error_20, density) },
    modifier = modifier,
    density = density,
    time = time,
    thirdLine = status,
    trailing = trailing,
  )
}
