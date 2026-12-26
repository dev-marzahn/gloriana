package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Greeting
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.inkOf
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.greeting_next
import dev.marzahn.gloriana.ui.resources.greeting_previous
import dev.marzahn.gloriana.ui.resources.picker_back
import dev.marzahn.gloriana.ui.resources.picker_count
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class GreetingReaderTest {
  private val statusBar = 40.dp
  private val navigationBar = 24.dp
  private val second = "The lamp was already lit when she came down the stairs."
  private val character = StartCharacter(Uuid.random(), "Ada", listOf("The tide came in.", second))

  @Test
  fun `the full-screen greeting reader insets the safe area once and its header clears the text`() =
    runComposeUiTest {
      val safeArea = WindowInsets(top = statusBar, bottom = navigationBar)
      setContent {
        Box(Modifier.size(400.dp, 800.dp)) {
          GlorianaTheme(WidthClass.of(400.dp)) {
            GreetingPickerDialog(character, Greeting.First, {}, {}, safeArea)
          }
        }
      }
      onNodeWithText(second, substring = true).performClick()
      waitForIdle()

      val back = onNodeWithContentDescription(runBlocking { getString(Res.string.picker_back) })
        .getUnclippedBoundsInRoot()
      val count = onNodeWithText(runBlocking { getString(Res.string.picker_count, 2, 2) })
        .getUnclippedBoundsInRoot()
      val text = onNodeWithText(second).getUnclippedBoundsInRoot()
      val next = onNodeWithContentDescription(runBlocking { getString(Res.string.greeting_next) })
        .getUnclippedBoundsInRoot()
      val reader = onNode(isRoot() and hasAnyDescendant(hasText(second))).getUnclippedBoundsInRoot()
      val footGap = reader.bottom - next.bottom

      assertOn(text.left, inkOf(runBlocking { getString(Res.string.picker_back) }).start, "back arrow")
      assertTrue(back.top >= statusBar && back.top < statusBar * 2, "back at ${back.top}, status bar $statusBar")
      assertTrue(text.top >= back.bottom && text.top >= count.bottom, "text at ${text.top}, header ends ${back.bottom}")
      assertTrue(
        footGap >= navigationBar && footGap < navigationBar * 2,
        "the foot ends $footGap above the bottom, navigation bar $navigationBar",
      )
    }

  @Test
  fun `the reader has focus once open and the arrow keys change the greeting`() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        WithoutSystemBars { GreetingPickerDialog(character, Greeting.First, {}, {}) }
      }
    }
    onNodeWithText(second, substring = true).performClick()
    waitForIdle()
    val reader = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
    reader.assertIsFocused()
    onNodeWithText(text(Res.string.picker_count, 2, 2)).assertExists()

    reader.performKeyInput { pressKey(Key.DirectionLeft) }
    onNodeWithText(text(Res.string.picker_count, 1, 2)).assertExists()

    reader.performKeyInput { pressKey(Key.DirectionRight) }
    onNodeWithText(text(Res.string.picker_count, 2, 2)).assertExists()
    reader.assertIsFocused()
  }

  @Test
  fun `step buttons are large enough to touch and step between greetings`() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Column(Modifier.size(400.dp, 600.dp)) {
          GreetingReader(character.greetings, start = 0, onUse = {}, onBack = {})
        }
      }
    }
    val previous = stepButton(Res.string.greeting_previous)
    val next = stepButton(Res.string.greeting_next)
    listOf(previous, next).forEach {
      it.assertWidthIsAtLeast(PlatformMinimumTouchTarget).assertHeightIsAtLeast(PlatformMinimumTouchTarget)
    }
    previous.assertIsNotEnabled()
    next.assertIsEnabled()

    next.performClick()
    waitForIdle()
    previous.assertIsEnabled()
    next.assertIsNotEnabled()
  }

  @Test
  fun `step buttons mirror their icons once and step in RTL`() {
    val three = listOf("First", second, "Third")
    val (ltrPrev, ltrNext) = captureStepIcons(LayoutDirection.Ltr, three, start = 1)
    val (rtlPrev, rtlNext) = captureStepIcons(LayoutDirection.Rtl, three, start = 1)
    assertMirrored(ltrPrev, rtlPrev, "previous")
    assertMirrored(ltrNext, rtlNext, "next")

    runComposeUiTest {
      setReader(LayoutDirection.Rtl)
      val previous = stepButton(Res.string.greeting_previous)
      val next = stepButton(Res.string.greeting_next)
      assertTrue(previous.getUnclippedBoundsInRoot().left > next.getUnclippedBoundsInRoot().right)
      previous.assertIsNotEnabled()
      next.assertIsEnabled()

      next.performClick()
      waitForIdle()
      previous.assertIsEnabled()
      next.assertIsNotEnabled()
    }
  }

  private fun ComposeUiTest.setReader(
    direction: LayoutDirection = LayoutDirection.Ltr,
    greetings: List<String> = character.greetings,
    start: Int = 0,
  ) {
    setContent {
      CompositionLocalProvider(LocalLayoutDirection provides direction) {
        GlorianaTheme(WidthClass.Compact, dark = false) {
          Column(Modifier.size(400.dp, 600.dp)) {
            GreetingReader(greetings, start = start, onUse = {}, onBack = {})
          }
        }
      }
    }
  }

  private fun ComposeUiTest.stepButton(label: StringResource) =
    onNode(hasContentDescription(runBlocking { getString(label) }) and hasClickAction())

  private fun captureStepIcons(
    direction: LayoutDirection,
    greetings: List<String>,
    start: Int,
  ): Pair<List<List<Boolean>>, List<List<Boolean>>> {
    lateinit var previous: PixelMap
    lateinit var next: PixelMap
    runComposeUiTest {
      setReader(direction, greetings, start)
      waitForIdle()
      previous = stepButton(Res.string.greeting_previous).captureToImage().toPixelMap()
      next = stepButton(Res.string.greeting_next).captureToImage().toPixelMap()
    }
    return iconMask(previous) to iconMask(next)
  }

  private fun iconMask(pixels: PixelMap): List<List<Boolean>> {
    val inset = pixels.width / 4
    val container = LightLookColors.raised
    return (inset until pixels.height - inset).map { y ->
      (inset until pixels.width - inset).map { x -> isInk(pixels[x, y], container) }
    }
  }

  private fun assertMirrored(ltr: List<List<Boolean>>, rtl: List<List<Boolean>>, which: String) {
    assertTrue(ltr.any { row -> row.any { it } }, "expected $which icon ink in LTR")
    val width = ltr.first().size
    val mirroredLtr = ltr.map { row -> List(width) { x -> row[width - 1 - x] } }
    assertTrue(mirroredLtr == rtl, "expected RTL $which chevron to be the horizontal mirror of LTR")
  }

  private fun isInk(pixel: Color, container: Color): Boolean =
    abs(pixel.red - container.red) > 0.1f ||
      abs(pixel.green - container.green) > 0.1f ||
      abs(pixel.blue - container.blue) > 0.1f
}
