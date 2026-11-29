package dev.marzahn.gloriana.ui.connections

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.connection.api.HostModel
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

private val models = listOf(
  HostModel("gpt-small", "Small", 8_000),
  HostModel("llama-3-70b", "Llama 3 70B", null),
  HostModel("mistral-7b", null, null),
)

@OptIn(ExperimentalTestApi::class)
class ModelPickerSheetTest {
  private var picked: HostModel? = null

  private fun ComposeUiTest.show(current: String = "mistral-7b") = setContent {
    GlorianaTheme(WidthClass.Compact) {
      ModelPickerSheet("api.example.com", ModelList.Listed(models), current, { picked = it }, {}, {})
    }
  }

  @Test
  fun aRowShowsTheHostsNameWithTheIdUnderIt() = runComposeUiTest {
    show()
    onNodeWithText("Llama 3 70B").assertExists()
    onNodeWithText("llama-3-70b").assertExists()
    onNodeWithText("mistral-7b").assertIsSelected()
  }

  @Test
  fun theFilterMatchesTheNameOrTheId() = runComposeUiTest {
    show()
    onNode(hasText("Search 3 models")).performTextInput("llama 3")
    onNodeWithText("llama-3-70b").assertExists()
    assertEquals(0, onAllNodesWithText("gpt-small").fetchSemanticsNodes().size)
  }

  @Test
  fun aTapPicksTheHostsModel() = runComposeUiTest {
    show()
    onNodeWithText("Small").performClick()
    assertEquals(models.first(), picked)
  }

  @Test
  fun noMatchSaysSo() = runComposeUiTest {
    show()
    onNode(hasText("Search 3 models")).performTextInput("qwen")
    onNodeWithText("No models match \"qwen\".").assertExists()
  }

  @Test
  fun theCurrentModelComesFirstUntilASearchKeepsTheHostsOrder() {
    assertEquals(listOf("mistral-7b", "gpt-small", "llama-3-70b"), models.shownFor("", " mistral-7b ").map { it.id })
    assertEquals(listOf("llama-3-70b", "mistral-7b"), models.shownFor("7", "mistral-7b").map { it.id })
  }
}
