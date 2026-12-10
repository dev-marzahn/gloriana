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

  fun activate(token: LiveWebToken) {
    _activeToken.value = token
  }

  fun deactivate(token: LiveWebToken) {
    _activeToken.update { current -> if (current === token) null else current }
  }

  fun clear() {
    _activeToken.value = null
  }
}

object LiveViewport {
  fun isVisible(
    clippedTopPx: Float,
    clippedBottomPx: Float,
  ): Boolean = clippedBottomPx > clippedTopPx
}
