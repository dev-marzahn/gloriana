package dev.marzahn.gloriana.ui.connections

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions.CopyText
import androidx.compose.ui.semantics.SemanticsActions.OnClick
import androidx.compose.ui.semantics.SemanticsProperties.EditableText
import androidx.compose.ui.semantics.SemanticsProperties.Password
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
import androidx.compose.ui.test.SemanticsMatcher.Companion.keyIsDefined
import androidx.compose.ui.test.SemanticsMatcher.Companion.keyNotDefined
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

private const val FIELD = "secret"
private const val SHOW = "Show key"
private const val HIDE = "Hide key"
private const val KEY = "sk-harbor"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SecretFieldTest {
  private fun ComposeUiTest.showField() = setContent {
    GlorianaTheme(WidthClass.Compact) {
      var secret by remember { mutableStateOf(SecretText(KEY)) }
      SecretField(secret, { secret = it }, SecretLabels(SHOW, HIDE), Modifier.testTag(FIELD))
    }
  }

  private fun ComposeUiTest.press(label: String) =
    onNode(hasContentDescription(label) and hasClickAction()).performSemanticsAction(OnClick)

  private fun ComposeUiTest.selectTheWholeKey() =
    onNodeWithTag(FIELD).performTextInputSelection(TextRange(0, KEY.length))

  @Test
  fun `only a shown secret can be read and copied`() = runComposeUiTest {
    showField()
    selectTheWholeKey()
    onNodeWithTag(FIELD).assert(keyIsDefined(Password)).assert(keyNotDefined(CopyText))

    press(SHOW)
    selectTheWholeKey()
    onNodeWithTag(FIELD)
      .assert(expectValue(EditableText, AnnotatedString(KEY)))
      .assert(keyNotDefined(Password))
      .assert(keyIsDefined(CopyText))

    press(HIDE)
    selectTheWholeKey()
    onNodeWithTag(FIELD).assert(keyIsDefined(Password)).assert(keyNotDefined(CopyText))
  }

  @Test
  fun `showing and hiding a secret keeps its field focused`() = runComposeUiTest {
    showField()
    onNodeWithTag(FIELD).requestFocus()

    press(SHOW)
    onNodeWithTag(FIELD).assertIsFocused()

    press(HIDE)
    onNodeWithTag(FIELD).assertIsFocused()
  }

  @Test
  fun `a keyboard or screen reader stays on the button that shows the secret`() = runComposeUiTest {
    showField()
    val show = onNode(hasContentDescription(SHOW) and hasClickAction())
    show.requestFocus()
    val before = show.fetchSemanticsNode().id

    press(SHOW)

    val hide = onNode(hasContentDescription(HIDE) and hasClickAction()).assertIsFocused()
    assertEquals(before, hide.fetchSemanticsNode().id)
  }
}
