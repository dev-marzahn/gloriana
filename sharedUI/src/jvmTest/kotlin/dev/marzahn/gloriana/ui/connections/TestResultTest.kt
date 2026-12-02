package dev.marzahn.gloriana.ui.connections

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.host_said
import dev.marzahn.gloriana.ui.resources.host_said_closed
import dev.marzahn.gloriana.ui.testing.assertReadsWholeQuote
import dev.marzahn.gloriana.ui.testing.quotingErrors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertIs

private val Phone = 400.dp

@OptIn(ExperimentalTestApi::class)
class TestResultTest {
  @Test
  fun everyTestErrorQuotingTheHostsReplyExposesTheWholeQuoteToScreenReaders() = quotingErrors.forEach { error ->
    val failure = assertIs<Refusal.Host>(error.refusal(Probed(KeyContext.SavedKey, timeoutSeconds = 60))).failure
    runComposeUiTest {
      setContent { GlorianaTheme(WidthClass.of(Phone)) { TestResult(TestOutcome.Failed(failure)) } }

      assertReadsWholeQuote()
    }
  }

  @Test
  fun aHostMessageEndingItsOwnSentenceGetsNoAddedFullStop() = runComposeUiTest {
    val failure = HostFailure(HostProblem.HostError(500, "Not on this path."), KeyContext.SavedKey)
    setContent { GlorianaTheme(WidthClass.of(Phone)) { TestResult(TestOutcome.Failed(failure)) } }

    val closed = runBlocking { getString(Res.string.host_said_closed, "Not on this path.") }
    val doubled = runBlocking { getString(Res.string.host_said, "Not on this path.") }
    onNodeWithText(closed, substring = true).assertExists()
    onNodeWithText(doubled, substring = true).assertDoesNotExist()
  }
}
