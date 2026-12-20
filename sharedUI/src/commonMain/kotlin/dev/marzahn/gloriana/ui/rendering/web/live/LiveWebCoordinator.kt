package dev.marzahn.gloriana.ui.rendering.web.live

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

sealed interface LiveOwnerKey {
  data class Message(val messageId: Uuid, val swipeIndex: Int) : LiveOwnerKey

  data object Standalone : LiveOwnerKey
}

class LiveWebToken(val ownerKey: LiveOwnerKey)

class LiveWebCoordinator {
  private val _activeToken = MutableStateFlow<LiveWebToken?>(null)
  val activeToken: StateFlow<LiveWebToken?> = _activeToken.asStateFlow()

  internal class RunRequest(val owner: LiveOwnerKey, val saved: Boolean = false)

  private val _awaitingScripts = MutableStateFlow<RunRequest?>(null)
  internal val awaitingScripts = _awaitingScripts.asStateFlow()

  fun activate(token: LiveWebToken) {
    _awaitingScripts.value = null
    _activeToken.value = token
  }

  fun deactivate(token: LiveWebToken) {
    _activeToken.update { current -> if (current === token) null else current }
  }

  fun goLiveOnceScriptsRun(ownerKey: LiveOwnerKey): (Boolean) -> Unit {
    val request = RunRequest(ownerKey)
    _awaitingScripts.value = request
    return { saved ->
      _awaitingScripts.compareAndSet(request, if (saved) RunRequest(ownerKey, saved = true) else null)
    }
  }

  fun stopAwaitingScripts(ownerKey: LiveOwnerKey) {
    _awaitingScripts.update { current -> current?.takeUnless { it.owner == ownerKey } }
  }

  internal fun runIfSaved(request: RunRequest, token: LiveWebToken) {
    if (request.saved && request.owner == token.ownerKey && _awaitingScripts.compareAndSet(request, null)) {
      _activeToken.value = token
    }
  }

  fun clear() {
    _activeToken.value = null
    _awaitingScripts.value = null
  }
}

object LiveViewport {
  fun isVisible(
    clippedTopPx: Float,
    clippedBottomPx: Float,
  ): Boolean = clippedBottomPx > clippedTopPx
}
