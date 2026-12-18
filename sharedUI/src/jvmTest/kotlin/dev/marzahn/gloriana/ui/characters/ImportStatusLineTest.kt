package dev.marzahn.gloriana.ui.characters

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ImportStatusLineTest {
  @Test
  fun aFileThatNeedsAnAnswerOffersChooseWhereTheQuestionCanBeReopened() = runComposeUiTest {
    var chose = false
    setContent { Themed { ImportStatusLine(RunningStatus.NeedsAnswer, onChoose = { chose = true }) } }

    onNodeWithText("Already in your library").assertExists()
    onNodeWithText("Choose").performClick()
    assertTrue(chose)
  }

  @Test
  fun aFileThatNeedsAnAnswerOffersNoChooseWhereTheQuestionIsAlreadyShown() = runComposeUiTest {
    setContent { Themed { ImportStatusLine(RunningStatus.NeedsAnswer, onChoose = null) } }

    onNodeWithText("Already in your library").assertExists()
    onAllNodesWithText("Choose").assertCountEquals(0)
  }

  @Test
  fun anImportingFileSaysSo() = runComposeUiTest {
    setContent { Themed { ImportStatusLine(RunningStatus.Importing, onChoose = null) } }

    onNodeWithText("Importing…").assertExists()
  }
}

private val PhoneWidth = 390.dp

@Composable
private fun Themed(content: @Composable () -> Unit) = GlorianaTheme(WidthClass.of(PhoneWidth), content = content)
