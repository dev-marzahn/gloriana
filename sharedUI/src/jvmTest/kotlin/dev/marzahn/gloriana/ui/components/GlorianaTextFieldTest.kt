package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties.EditableText
import androidx.compose.ui.semantics.SemanticsProperties.Text as SpokenText
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

private const val FIELD = "field"
private const val WITH_SUFFIX = "field with a suffix"
private const val WITH_TRAILING = "field with a trailing button"
private const val BUTTON = "Show value"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class GlorianaTextFieldTest {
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
