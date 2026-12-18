package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

private const val FIELD = "field"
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
  fun aPhoneFieldIs40dpTall() = runComposeUiTest {
    show(WidthClass.Compact)
    onNodeWithTag(FIELD).assertHeightIsEqualTo(40.dp)
  }

  @Test
  fun aMediumFieldIs40dpTall() = runComposeUiTest {
    show(WidthClass.Medium, suffix = "seconds")
    onNodeWithTag(FIELD).assertHeightIsEqualTo(40.dp)
  }

  @Test
  fun anExpandedFieldIs36dpTallEvenWithATrailingButton() = runComposeUiTest {
    show(WidthClass.Expanded, trailing = true)
    onNodeWithTag(FIELD).assertHeightIsEqualTo(36.dp)
  }

  @Test
  fun theTrailingButtonsTargetReaches24dpFromItsCentrePastTheOutline() = runComposeUiTest {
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
    button.performTouchInput { click(Offset(centerX, centerY - 23.dp.toPx())) }
    button.performTouchInput { click(Offset(centerX + 23.dp.toPx(), centerY)) }
    assertEquals(2, taps)
  }
}
