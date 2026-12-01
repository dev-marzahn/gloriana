package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.reason_host_error_unknown
import dev.marzahn.gloriana.ui.resources.reason_unexpected
import dev.marzahn.gloriana.ui.resources.reply_failed_because
import dev.marzahn.gloriana.ui.resources.reply_step_gloriana
import dev.marzahn.gloriana.ui.resources.reply_step_host_error
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

private class ShownCopy(val headline: String, val detail: String)

@OptIn(ExperimentalTestApi::class)
class FailureCopyTest {
  private fun shown(failure: ReplyFailure): ShownCopy {
    var shown: ShownCopy? = null
    runComposeUiTest {
      setContent {
        val copy = failureCopy(failure, hadText = false, connection = null, FailedRequest.Reply)
        shown = ShownCopy(copy.headline.text, copy.detail)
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
    assertEquals(expected.detail, actual.detail)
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
}
