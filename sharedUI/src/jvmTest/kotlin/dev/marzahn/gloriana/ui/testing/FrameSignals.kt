package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import kotlinx.coroutines.runBlocking

private const val FRAME_LIMIT = 625

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.awaitOnFrames(description: String, ready: () -> Boolean) {
  repeat(FRAME_LIMIT) {
    if (ready()) return
    mainClock.advanceTimeByFrame()
  }
  check(ready()) { "Still waiting after $FRAME_LIMIT frames: $description" }
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.awaitNode(matcher: SemanticsMatcher) {
  val nodes = onAllNodes(matcher)
  awaitOnFrames("Missing node: ${matcher.description}") { nodes.fetchSemanticsNodes().isNotEmpty() }
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.awaitGone(matcher: SemanticsMatcher) {
  val nodes = onAllNodes(matcher)
  awaitOnFrames("Node still present: ${matcher.description}") { nodes.fetchSemanticsNodes().isEmpty() }
}

internal fun interface SnapshotSource<T> {
  suspend fun readCurrent(): T
}

@OptIn(ExperimentalTestApi::class)
internal fun <T> ComposeUiTest.awaitSignal(description: String, source: SnapshotSource<T>, ready: (T) -> Boolean): T =
  runBlocking {
    repeat(FRAME_LIMIT) { attempt ->
      if (attempt > 0) mainClock.advanceTimeByFrame()
      val snapshot = source.readCurrent()
      if (ready(snapshot)) return@runBlocking snapshot
    }
    error("Still waiting after $FRAME_LIMIT snapshots: $description")
  }

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.withManualClock(block: () -> Unit) {
  val previous = mainClock.autoAdvance
  mainClock.autoAdvance = false
  try {
    block()
  } finally {
    mainClock.autoAdvance = previous
  }
}
