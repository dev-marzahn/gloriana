package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.keys.SealedSecret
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
  ): ShownCopy {
    var shown: ShownCopy? = null
    runComposeUiTest {
      setContent {
        val copy = failureCopy(failure, atFailure, hadText = false, FailedRequest.Reply)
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
  fun aGlorianaProblemReadsAsUnexpectedWithTheRestartStep() {
    assertShows(
      expected(Res.string.reason_unexpected, Res.string.reply_step_gloriana),
      shown(ReplyFailure.GlorianaProblem),
    )
  }

  @Test
  fun aRecordedNoKey401UsesNoKeyWords() {
    val atFailure = testConnection(name = "Home box", key = null)

    val actual = shown(ReplyFailure.Host(ModelApiError.KeyRejected(401, "")), atFailure)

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

    val actual = shown(ReplyFailure.Host(ModelApiError.KeyRejected(401, "")), atFailure)

    val expectedHeadline = runBlocking {
      getString(Res.string.reply_failed_because, getString(Res.string.reply_reason_key_rejected, "Work", 401))
    }
    val expectedStep = runBlocking { getString(Res.string.reply_step_replace_key, "Work") }
    assertEquals(expectedHeadline, actual.headline)
    assertEquals(expectedStep, actual.step)
    assertTrue(actual.opensConnection)
  }
}
