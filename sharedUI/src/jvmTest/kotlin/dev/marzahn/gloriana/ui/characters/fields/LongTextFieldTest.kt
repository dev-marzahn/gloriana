package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

private const val LABEL = "Scenario"
private const val WRITTEN = "A **ball** at the palace."

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class LongTextFieldTest {
  private val renderedField = hasContentDescription(LABEL) and
    SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(WRITTEN)) and
    hasSetTextAction() and hasClickAction()

  private fun showsText(part: String) = SemanticsMatcher("shows text with $part") { node ->
    node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.any { part in it.text }
  }

  @Test
  fun theRenderedViewIsOneTextFieldWithItsLabelAndTheTextAsWritten() = runComposeUiTest {
    var text by mutableStateOf(WRITTEN)
    setContent { GlorianaTheme(WidthClass.Compact) { LongTextField(LABEL, text, { text = it }) } }

    onNode(renderedField).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
    onAllNodes(showsText("ball")).assertCountEquals(0)

    onNode(renderedField).performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("Rewritten.")) }
    assertEquals("Rewritten.", text)
  }

  @Test
  fun clickingTheRenderedViewFocusesTheField() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        var text by remember { mutableStateOf(WRITTEN) }
        LongTextField(LABEL, text, { text = it })
      }
    }

    onNode(renderedField).performClick()
    waitUntil { onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
  }
}
