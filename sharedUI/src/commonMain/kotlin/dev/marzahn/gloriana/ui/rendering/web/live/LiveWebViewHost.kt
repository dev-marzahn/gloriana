package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.ui.rendering.web.WebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LiveWebRequest(
  val page: WebPage,
  val environment: SnapshotEnvironment,
  val javaScriptRequested: Boolean,
  val sections: SectionInput? = null,
)

sealed interface LiveWebState {
  data object Loading : LiveWebState

  data class Active(val javaScriptRunning: Boolean) : LiveWebState

  data object Failed : LiveWebState
}

interface LiveWebViewHost {
  val isSupported: Boolean

  @Composable
  fun Content(
    request: LiveWebRequest,
    initialHeightPx: Int,
    onStateChange: (LiveWebState) -> Unit,
    onLinkTap: (String) -> Unit,
    modifier: Modifier,
  )
}

object UnsupportedLiveWebViewHost : LiveWebViewHost {
  override val isSupported: Boolean = false

  @Composable
  override fun Content(
    request: LiveWebRequest,
    initialHeightPx: Int,
    onStateChange: (LiveWebState) -> Unit,
    onLinkTap: (String) -> Unit,
    modifier: Modifier,
  ) = Unit
}

internal enum class LiveReleasePolicy {
  Reuse,
  Discard,
}

private suspend fun Job.runUntilItEnds(block: suspend () -> Unit) = coroutineScope {
  val running = launch { block() }
  join()
  running.cancel()
}

internal interface LivePageSteps<in T : WebRenderer> {
  suspend fun prepare(renderer: T) = Unit

  suspend fun loadAndAwait(renderer: T): Boolean

  fun onReady(renderer: T?) = Unit

  suspend fun awaitShown(renderer: T) = Unit

  suspend fun cleanUp(renderer: T) = Unit

  fun processOf(renderer: T): Job = Job()
}

@Suppress("TooGenericExceptionCaught")
internal suspend fun <T : WebRenderer> runPooledLiveSession(
  pool: WebRendererPool<T>,
  dark: Boolean,
  steps: LivePageSteps<T>,
  releasePolicy: LiveReleasePolicy = LiveReleasePolicy.Reuse,
  onStateChange: (LiveWebState) -> Unit,
) {
  onStateChange(LiveWebState.Loading)
  val acquired = try {
    pool.acquire(dark)
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (_: Throwable) {
    onStateChange(LiveWebState.Failed)
    return
  }
  try {
    steps.prepare(acquired)
    if (steps.loadAndAwait(acquired)) {
      steps.onReady(acquired)
      val process = steps.processOf(acquired)
      process.runUntilItEnds {
        steps.awaitShown(acquired)
        if (process.isActive) {
          onStateChange(LiveWebState.Active(javaScriptRunning = acquired.javaScriptEnabled))
        }
      }
    }
    onStateChange(LiveWebState.Failed)
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (_: Throwable) {
    onStateChange(LiveWebState.Failed)
  } finally {
    steps.onReady(null)
    withContext(NonCancellable) {
      try {
        failingAs(Unit) { steps.cleanUp(acquired) }
      } finally {
        failingAs(Unit) {
          when (releasePolicy) {
            LiveReleasePolicy.Reuse -> pool.release(acquired)
            LiveReleasePolicy.Discard -> pool.discard(acquired)
          }
        }
      }
    }
  }
}
