package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.ui.rendering.web.WebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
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

@Suppress("TooGenericExceptionCaught")
internal suspend fun <T : WebRenderer> runPooledLiveSession(
  pool: WebRendererPool<T>,
  dark: Boolean,
  prepare: suspend (T) -> Unit,
  loadAndAwait: suspend (T) -> Boolean,
  onReady: (T?) -> Unit,
  onCleanup: suspend (T) -> Unit,
  onStateChange: (LiveWebState) -> Unit,
  releasePolicy: LiveReleasePolicy = LiveReleasePolicy.Reuse,
  awaitShown: suspend (T) -> Unit = {},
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
    prepare(acquired)
    val loaded = loadAndAwait(acquired)
    if (!loaded) {
      onStateChange(LiveWebState.Failed)
      return
    }
    onReady(acquired)
    awaitShown(acquired)
    onStateChange(LiveWebState.Active(javaScriptRunning = acquired.javaScriptEnabled))
    awaitCancellation()
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (_: Throwable) {
    onStateChange(LiveWebState.Failed)
  } finally {
    onReady(null)
    withContext(NonCancellable) {
      try {
        failingAs(Unit) { onCleanup(acquired) }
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
