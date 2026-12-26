package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsProperties.EditableText
import androidx.compose.ui.semantics.SemanticsProperties.Text as SpokenText
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.testing.containsNear
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val FIELD = "field"
private const val LABELLED = "field with its label"
private const val WITH_SUFFIX = "field with a suffix"
private const val WITH_TRAILING = "field with a trailing button"
private const val BUTTON = "Show value"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class GlorianaTextFieldTest {
  private fun ComposeUiTest.show(widthClass: WidthClass, trailing: Boolean = false, suffix: String? = null) {
    setContent {
      GlorianaTheme(widthClass) {
        GlorianaTextField(
          value = "text",
          onValueChange = {},
          modifier = Modifier.testTag(FIELD),
          suffix = suffix,
          trailing = if (trailing) ({ Text("x") }) else null,
        )
      }
    }
  }

  @Test
  fun onAPhoneASuffixOrTrailingButtonLeavesTheFieldAsTallAsAPlainOne() =
    assertWhateverEndsTheFieldLeavesItsHeight(WidthClass.Compact)

  @Test
  fun onExpandedASuffixOrTrailingButtonLeavesTheFieldAsTallAsAPlainOne() =
    assertWhateverEndsTheFieldLeavesItsHeight(WidthClass.Expanded)

  private fun assertWhateverEndsTheFieldLeavesItsHeight(widthClass: WidthClass) = runComposeUiTest {
    setContent {
      GlorianaTheme(widthClass) {
        Column {
          GlorianaTextField("text", {}, Modifier.testTag(FIELD))
          GlorianaTextField("text", {}, Modifier.testTag(WITH_SUFFIX), suffix = "seconds")
          GlorianaTextField("text", {}, Modifier.testTag(WITH_TRAILING), trailing = { Text("x") })
        }
      }
    }
    val plain = onNodeWithTag(FIELD).getUnclippedBoundsInRoot()
    onNodeWithTag(WITH_SUFFIX).assertHeightIsEqualTo(plain.height)
    onNodeWithTag(WITH_TRAILING).assertHeightIsEqualTo(plain.height)
  }

  @Test
  fun aHiddenSecretIsReadAloudAsBulletsOnly() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaTextField(
          value = "text",
          onValueChange = {},
          modifier = Modifier.testTag(FIELD),
          hidden = true,
          trailing = { Text("x") },
        )
      }
    }
    onNodeWithTag(FIELD).assert(SemanticsMatcher.expectValue(EditableText, AnnotatedString("••••")))
    onNode(SemanticsMatcher.expectValue(SpokenText, listOf(AnnotatedString("text"))), useUnmergedTree = true)
      .assertDoesNotExist()
  }

  @Test
  fun aPhoneFieldIsTouchHeight() = runComposeUiTest {
    show(WidthClass.Compact)
    onNodeWithTag(FIELD).assertHeightIsEqualTo(ElizabethTokens.targetTouch)
  }

  @Test
  fun aMediumFieldIsTouchHeight() = runComposeUiTest {
    show(WidthClass.Medium, suffix = "seconds")
    onNodeWithTag(FIELD).assertHeightIsEqualTo(ElizabethTokens.targetTouch)
  }

  @Test
  fun anExpandedUnlabelledFieldIsDenseHeightEvenWithATrailingButton() = runComposeUiTest {
    show(WidthClass.Expanded, trailing = true)
    onNodeWithTag(FIELD).assertHeightIsEqualTo(ElizabethTokens.targetDense)
  }

  @Test
  fun aFieldShowsRestHoverFocusErrorAndDisabledStates() = runComposeUiTest {
    var error by mutableStateOf<String?>(null)
    var enabled by mutableStateOf(true)
    var surface3 = Color.Unspecified
    var raised = Color.Unspecified
    var accent = Color.Unspecified
    var dangerContainer = Color.Unspecified
    var surface2 = Color.Unspecified
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        surface3 = GlorianaTheme.colors.surface3
        raised = GlorianaTheme.colors.raised
        accent = GlorianaTheme.colors.accent
        dangerContainer = GlorianaTheme.colors.dangerContainer
        surface2 = GlorianaTheme.colors.surface2
        LabelledField("Name") {
          GlorianaTextField(
            value = "",
            onValueChange = {},
            modifier = Modifier.testTag(FIELD),
            enabled = enabled,
            error = error,
          )
        }
      }
    }
    val field = onNodeWithTag(FIELD)
    val restPixels = field.captureToImage().toPixelMap()
    assertTrue(restPixels.containsNear(surface3), "rest field should fill with surface3")

    field.performMouseInput { enter(center) }
    waitForIdle()
    val hoverPixels = field.captureToImage().toPixelMap()
    assertTrue(!hoverPixels[hoverPixels.width / 2, 4].near(surface3), "hover should tint the rest fill")

    field.requestFocus()
    waitForIdle()
    val focusPixels = field.captureToImage().toPixelMap()
    assertTrue(focusPixels.containsNear(raised), "focused field should fill with surface")
    assertTrue(focusPixels.containsNear(accent), "focused field should draw accent inset edge")

    error = "Required"
    waitForIdle()
    val errorPixels = field.captureToImage().toPixelMap()
    assertTrue(errorPixels.containsNear(dangerContainer), "invalid field should fill with dangerContainer")

    error = null
    enabled = false
    waitForIdle()
    val disabledPixels = field.captureToImage().toPixelMap()
    assertTrue(disabledPixels.containsNear(surface2), "disabled field should fill with surface2")
  }

  @Test
  fun aFailedEditStaysInPlaceAndShowsErrorWithoutMovingFocus() = runComposeUiTest {
    var text by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        LabelledField("Port", error = error) {
          GlorianaTextField(
            value = text,
            onValueChange = { next ->
              text = next
              error = if (next.toIntOrNull() == null) "Enter a whole number" else null
            },
            modifier = Modifier.testTag(FIELD),
            error = error,
          )
        }
      }
    }
    val field = onNodeWithTag(FIELD)
    field.requestFocus()
    field.performTextInput("abc")
    waitForIdle()
    field.assertIsFocused()
    field.assertTextContains("abc")
    onNodeWithText("Enter a whole number").assertExists()
    onNode(SemanticsMatcher.expectValue(SemanticsProperties.Error, "Enter a whole number")).assertExists()
  }

  @Test
  fun labelledFieldDrawsOnlyTheInsideLabelOnTheFirstFrame() = runComposeUiTest {
    mainClock.autoAdvance = false
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        LabelledField("Name") {
          GlorianaTextField(value = "", onValueChange = {}, modifier = Modifier.testTag(FIELD))
        }
      }
    }
    onAllNodesWithText("Name", useUnmergedTree = true).assertCountEquals(1)
  }

  @Test
  fun labelledFieldRoutesItsLabelInsideTheTextField() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        LabelledField("Name", optional = true) {
          GlorianaTextField(value = "", onValueChange = {}, modifier = Modifier.testTag(FIELD))
        }
      }
    }
    val fieldBounds = onNodeWithTag(FIELD).getBoundsInRoot()
    val labelBounds = onNodeWithText("Name · optional", useUnmergedTree = true).getBoundsInRoot()
    assertTrue(
      labelBounds.top >= fieldBounds.top && labelBounds.bottom <= fieldBounds.bottom,
      "label $labelBounds should sit inside field $fieldBounds",
    )
  }

  @Test
  fun aLabelAboveItsFieldLeavesThePlaceholderShownAtRest() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        LabelledField("Delay until recursion", labelPlace = LabelPlace.Above) {
          GlorianaTextField("", {}, Modifier.width(96.dp).testTag(FIELD), placeholder = "Off")
        }
      }
    }
    val label = onNodeWithText("Delay until recursion", useUnmergedTree = true).getBoundsInRoot()
    val field = onNodeWithTag(FIELD).getBoundsInRoot()
    assertTrue(label.bottom <= field.top, "label $label should sit above field $field")
    onNodeWithText("Off", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun aLabelAboveItsFieldFadesWhileTheFieldIsDisabled() = runComposeUiTest {
    var enabled by mutableStateOf(true)
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        LabelledField("Depth", labelPlace = LabelPlace.Above) {
          GlorianaTextField("4", {}, enabled = enabled)
        }
      }
    }
    fun labelPixels(): IntArray {
      waitForIdle()
      return onNodeWithText("Depth", useUnmergedTree = true).captureToImage().toPixelMap().buffer
    }
    val whileEnabled = labelPixels()
    enabled = false
    assertFalse(whileEnabled.contentEquals(labelPixels()), "the label should fade with its field")
    enabled = true
    assertContentEquals(whileEnabled, labelPixels())
  }

  @Test
  fun aLabelledFieldHoldingOneLineIsTouchHeight() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        LabelledField("Name") { GlorianaTextField("Ada", {}, Modifier.testTag(FIELD), trailing = { Text("x") }) }
      }
    }
    onNodeWithTag(FIELD).assertHeightIsEqualTo(ElizabethTokens.targetTouch)
  }

  @Test
  fun aLabelledEmptyFieldStillShowsItsTrailingButton() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        LabelledField("Password") {
          GlorianaTextField(
            value = "",
            onValueChange = {},
            modifier = Modifier.testTag(FIELD),
            trailing = { GlorianaIconButton(Res.drawable.ic_close, BUTTON, {}) },
          )
        }
      }
    }
    onNode(hasContentDescription(BUTTON), useUnmergedTree = true).assertExists()
  }

  @Test
  fun aLabelledFieldWithoutANoteLeavesNoSpaceUnderIt() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        LabelledField("Name", Modifier.testTag(LABELLED)) {
          GlorianaTextField(value = "", onValueChange = {}, modifier = Modifier.testTag(FIELD))
        }
      }
    }
    val field = onNodeWithTag(FIELD).getUnclippedBoundsInRoot()
    onNodeWithTag(LABELLED).assertHeightIsEqualTo(field.height)
  }

  @Test
  fun aTouchPastTheOutlineStillReachesTheTrailingButton() = runComposeUiTest {
    var taps = 0
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaTextField(
          value = "text",
          onValueChange = {},
          modifier = Modifier.padding(24.dp).testTag(FIELD),
          trailing = { GlorianaIconButton(Res.drawable.ic_close, BUTTON, { taps++ }) },
        )
      }
    }
    val button = onNode(hasContentDescription(BUTTON), useUnmergedTree = true)
    val justInsideTheTarget = PlatformMinimumTouchTarget / 2 - 1.dp
    button.performTouchInput { click(Offset(centerX, centerY - justInsideTheTarget.toPx())) }
    button.performTouchInput { click(Offset(centerX + justInsideTheTarget.toPx(), centerY)) }
    assertEquals(2, taps)
  }
}
