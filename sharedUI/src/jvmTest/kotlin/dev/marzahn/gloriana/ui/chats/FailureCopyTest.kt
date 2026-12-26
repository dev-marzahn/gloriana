package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.HeldSecrets
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import dev.marzahn.gloriana.logic.keys.SealedSecret
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.logic.summary.SummarySetupFingerprint
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.reason_host_error_unknown
import dev.marzahn.gloriana.ui.resources.reason_refused
import dev.marzahn.gloriana.ui.resources.reason_unexpected
import dev.marzahn.gloriana.ui.resources.reply_failed_because
import dev.marzahn.gloriana.ui.resources.reply_reason_key_rejected
import dev.marzahn.gloriana.ui.resources.reply_step_gloriana
import dev.marzahn.gloriana.ui.resources.reply_step_host_error
import dev.marzahn.gloriana.ui.resources.reply_step_no_key
import dev.marzahn.gloriana.ui.resources.reply_step_replace_key
import dev.marzahn.gloriana.ui.testing.hostSayingNothing
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private class ShownCopy(val headline: String, val step: String, val opensConnection: Boolean = false)

private val TestConnection = testConnection(name = "")

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class FailureCopyTest {
  private fun shown(
    failure: ReplyFailure,
    atFailure: Connection = TestConnection,
    request: FailedRequest = FailedRequest.Reply,
  ): ShownCopy {
    var shown: ShownCopy? = null
    runComposeUiTest {
      setContent {
        val copy = failureCopy(failure, atFailure, hadText = false, request)
        shown = ShownCopy(copy.headline.text, copy.step, copy.opensConnection)
      }
      waitForIdle()
    }
    return checkNotNull(shown)
  }

  private fun expected(reason: StringResource, step: StringResource) = runBlocking {
    ShownCopy(getString(Res.string.reply_failed_because, getString(reason)), getString(step, ""))
  }

  private fun assertShows(expected: ShownCopy, actual: ShownCopy) {
    assertEquals(expected.headline, actual.headline)
    assertEquals(expected.step, actual.step)
  }

  @Test
  fun aRefusedReplyReadsAsAnUnknownHostError() {
    assertShows(
      expected(Res.string.reason_host_error_unknown, Res.string.reply_step_host_error),
      shown(ReplyFailure.Refused),
    )
  }

  @Test
  fun anUnusableSummaryReadsTheSameReasonInTheWarningAndOnItsLogsPage() {
    val atFailure = testConnection(name = "Home box")
    val cases = listOf(
      Triple(
        ReplyFailure.Refused,
        "the host refused to summarise this",
        "Pick another Connection or change the prompt in Summary settings, then retry.",
      ),
      Triple(
        ReplyFailure.SummaryTooLong,
        "the summary was too long for its token limit",
        "Ask for a shorter summary in Summary settings, or set a higher token limit in Home box's custom body, " +
          "then retry.",
      ),
      Triple(
        ReplyFailure.EndedEarly,
        "the host's reply ended early",
        "Retry, or check your internet and Home box if it keeps happening.",
      ),
    )
    cases.forEach { (failure, reason, step) -> assertSummaryReads(reason, step, failure, atFailure) }
  }

  private fun assertSummaryReads(reason: String, step: String, failure: ReplyFailure, atFailure: Connection) =
    runComposeUiTest {
      var warned: String? = null
      var logged: FailureCopy? = null
      setContent {
        warned = summaryFailureReason(SummaryFailure.RequestFailed(failure, atFailure, Uuid.random()))?.text
        logged = failureCopy(failure, atFailure, hadText = true, FailedRequest.Summarisation)
      }
      waitForIdle()
      assertEquals(reason, warned)
      assertEquals("The Snippet failed: $reason.", logged?.headline?.text)
      assertEquals(step, logged?.step)
    }

  @Test
  fun aCutOffSummaryNamesItsTokenLimitInTheWarningThatStoppedTheChat() = runComposeUiTest {
    var warned: String? = null
    setContent { warned = summaryFailureReason(SummaryFailure.CutOff(SummarySetupFingerprint("setup")))?.text }
    waitForIdle()
    assertEquals("the summary was too long for its token limit", warned)
  }

  @Test
  fun aCutOffImproveWritingNamesItsTokenLimitAndTheConnectionThatSetsIt() {
    assertShows(
      ShownCopy(
        "Improve writing failed: the reply was cut off at its token limit.",
        "Shorten your draft, or set a higher token limit in Home box's custom body, then retry.",
      ),
      shown(ReplyFailure.WritingTooLong, testConnection(name = "Home box"), FailedRequest.ImproveWriting),
    )
  }

  @Test
  fun afterARestartSummariesAndImproveWritingPointToTheirOwnSettingsWithoutNamingAConnection() {
    val steps = mapOf(
      FailedRequest.Summarisation to
        "Retry, or check the Connection in Summary settings if it keeps happening.",
      FailedRequest.ImproveWriting to
        "Retry, or check the Connection in Improve writing settings if it keeps happening.",
    )
    steps.forEach { (request, step) ->
      listOf(testConnection(name = "Home box"), null).forEach { chatsConnection ->
        runComposeUiTest {
          var copy: FailureCopy? = null
          setContent { copy = restartCopy(chatsConnection, hadText = false, request) }
          waitForIdle()
          assertEquals(step, copy?.step)
        }
      }
    }
  }

  @Test
  fun keysThatCannotBeOpenedAreNamedForASummaryAndGlorianasProblemForOtherRequests() {
    val step = "Retry, or restart Gloriana if it keeps happening."
    val errors = listOf(
      ModelApiError.KeysMissing(HeldSecrets.Key),
      ModelApiError.KeysNotOpened(KeysBlocked.Locked, HeldSecrets.Key),
      ModelApiError.KeysNotOpened(KeysBlocked.Unreadable, HeldSecrets.Key),
    )
    errors.map(ReplyFailure::Host).forEach { failure ->
      assertSummaryReads("the Connection's key couldn't be read", step, failure, TestConnection)
      assertShows(
        ShownCopy("The reply failed: Gloriana ran into a problem of its own.", step),
        shown(failure),
      )
      assertShows(
        ShownCopy("Improve writing failed: Gloriana ran into a problem of its own.", step),
        shown(failure, request = FailedRequest.ImproveWriting),
      )
    }
  }

  @Test
  fun aGlorianaProblemReadsAsUnexpectedWithTheRestartStep() {
    assertShows(
      expected(Res.string.reason_unexpected, Res.string.reply_step_gloriana),
      shown(ReplyFailure.GlorianaProblem),
    )
  }

  @Test
  fun aRecordedNoKey401UsesNoKeyWords() {
    val atFailure = testConnection(name = "Home box", key = null)

    val actual = shown(ReplyFailure.Host(ModelApiError.KeyRejected(401, hostSayingNothing)), atFailure)

    val expectedHeadline = runBlocking {
      getString(Res.string.reply_failed_because, getString(Res.string.reason_refused, 401))
    }
    val expectedStep = runBlocking { getString(Res.string.reply_step_no_key, "Home box") }
    assertEquals(expectedHeadline, actual.headline)
    assertEquals(expectedStep, actual.step)
    assertFalse(actual.opensConnection)
  }

  @Test
  fun aRecordedKeyRejected401UsesRejectedKeyWords() {
    val atFailure = testConnection(name = "Work", key = SealedSecret(byteArrayOf(1)))

    val actual = shown(ReplyFailure.Host(ModelApiError.KeyRejected(401, hostSayingNothing)), atFailure)

    val expectedHeadline = runBlocking {
      getString(Res.string.reply_failed_because, getString(Res.string.reply_reason_key_rejected, "Work", 401))
    }
    val expectedStep = runBlocking { getString(Res.string.reply_step_replace_key, "Work") }
    assertEquals(expectedHeadline, actual.headline)
    assertEquals(expectedStep, actual.step)
    assertTrue(actual.opensConnection)
  }
}
