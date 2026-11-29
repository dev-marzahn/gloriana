package dev.marzahn.gloriana.ui.connections

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.testing.assertReadsWholeQuote
import dev.marzahn.gloriana.ui.testing.quotingErrors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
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
}
