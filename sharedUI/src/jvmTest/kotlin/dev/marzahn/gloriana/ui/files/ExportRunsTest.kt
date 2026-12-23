package dev.marzahn.gloriana.ui.files

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.files.ByteSink
import dev.marzahn.gloriana.logic.files.ExportDestination
import dev.marzahn.gloriana.logic.files.ExportFailure
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.files.ExportWrite
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_export_failed
import dev.marzahn.gloriana.ui.testing.textsQueuedOnceDone
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private object NowhereDestination : ExportDestination {
  override fun write(content: (ByteSink) -> Unit): ExportWrite = error("Never written in these tests")
}

@OptIn(ExperimentalCoroutinesApi::class)
class ExportRunsTest {
  private val messages = AppMessages()
  private val scope = ApplicationScope(UnconfinedTestDispatcher()) { throw it }
  private val runs = ExportRuns(scope, messages) { _, _ -> }
  private val id = Uuid.random()
  private val failed = ExportOutcome.NotSaved(ExportProblem(ExportFailure.CantWrite, incompleteFileLeft = false))

  @Test
  fun aFailureWhileThePageIsShownLeavesTheNoteAndNoSnackbar(): Unit = runBlocking {
    runs.pageShown(id)

    runs.start(id, SaveTarget(NowhereDestination, "a.json")) { failed }

    assertEquals(emptyList(), messages.textsQueuedOnceDone(scope))
    assertIs<ExportState.NotSaved>(runs.state(id).first())
  }

  @Test
  fun aFailureAfterThePageIsHiddenPostsASnackbar(): Unit = runBlocking {
    runs.pageShown(id)
    runs.pageHidden(id)

    runs.start(id, SaveTarget(NowhereDestination, "a.json")) { failed }

    assertEquals(
      listOf(getString(Res.string.snack_export_failed, "a.json")),
      messages.textsQueuedOnceDone(scope),
    )
  }
}
