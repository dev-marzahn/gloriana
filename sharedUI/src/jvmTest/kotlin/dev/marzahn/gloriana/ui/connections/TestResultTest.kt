package dev.marzahn.gloriana.ui.connections

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.host_said
import dev.marzahn.gloriana.ui.resources.host_said_closed
import dev.marzahn.gloriana.ui.testing.QUOTED_BODY
import dev.marzahn.gloriana.ui.testing.QUOTED_MESSAGE
import dev.marzahn.gloriana.ui.testing.assertReadsWholeQuote
import dev.marzahn.gloriana.ui.testing.quotingErrors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertIs

private val Phone = 400.dp

private const val HTML_PAGE = "<!DOCTYPE html><html><body><h1>502 Bad Gateway</h1></body></html>"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class TestResultTest {
  @Test
  fun everyTestErrorQuotingTheHostsReplyExposesTheWholeQuoteToScreenReaders() = quotingErrors.forEach { error ->
    runComposeUiTest {
      showFailed(error)

      assertReadsWholeQuote()
    }
  }

  @Test
  fun aJsonBodyShowsOnlyTheHostsMessage() = runComposeUiTest {
    showFailed(ModelApiError.HostError(500, QUOTED_BODY))

    onNodeWithText(saidClosed(QUOTED_MESSAGE), substring = true).assertExists()
    onNodeWithText("invalid_api_key", substring = true).assertDoesNotExist()
  }

  @Test
  fun aShortPlainTextBodyShowsWithItsWhiteSpaceFolded() = runComposeUiTest {
    showFailed(ModelApiError.HostError(503, "Model is\n  overloaded,\ttry later"))

    onNodeWithText(said("Model is overloaded, try later"), substring = true).assertExists()
  }

  @Test
  fun anHtmlPageShowsNoItSaidLine() = runComposeUiTest {
    showFailed(ModelApiError.HostError(502, HTML_PAGE))

    onNodeWithText("Bad Gateway", substring = true).assertDoesNotExist()
    onNodeWithText(saidPrefix(), substring = true).assertDoesNotExist()
  }

  @Test
  fun aHostMessageEndingItsOwnSentenceGetsNoAddedFullStop() = runComposeUiTest {
    showFailed(ModelApiError.HostError(500, "Not on this path."))

    onNodeWithText(saidClosed("Not on this path."), substring = true).assertExists()
    onNodeWithText(said("Not on this path."), substring = true).assertDoesNotExist()
  }

  @Test
  fun aHostMessageWithoutItsOwnEndGetsAFullStop() = runComposeUiTest {
    showFailed(ModelApiError.HostError(500, """{"detail":"Not on this path"}"""))

    onNodeWithText(said("Not on this path"), substring = true).assertExists()
  }

  private fun ComposeUiTest.showFailed(error: ModelApiError) {
    val failure = assertIs<Refusal.Host>(error.refusal(Probed(KeyContext.SavedKey, timeoutSeconds = 60))).failure
    setContent { GlorianaTheme(WidthClass.of(Phone)) { TestResult(TestOutcome.Failed(failure)) } }
  }

  private fun said(message: String) = runBlocking { getString(Res.string.host_said, message) }

  private fun saidClosed(message: String) = runBlocking { getString(Res.string.host_said_closed, message) }

  private fun saidPrefix() = runBlocking { getString(Res.string.host_said, "") }.substringBefore('"')
}
