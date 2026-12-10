package dev.marzahn.gloriana.ui.rendering.web

import kotlinx.coroutines.CompletableDeferred
import org.cef.handler.CefLoadHandler

internal class DesktopLoadSignals {
  @Volatile private var expectedUrl: String? = null
  @Volatile private var deferred: CompletableDeferred<Boolean>? = null

  fun armLoadWait(url: String): CompletableDeferred<Boolean> {
    expectedUrl = url
    val next = CompletableDeferred<Boolean>()
    deferred = next
    return next
  }

  fun clearLoadWait() {
    expectedUrl = null
    deferred = null
  }

  fun onLoadEnd(url: String?) {
    val target = expectedUrl ?: return
    if (url == target) {
      deferred?.complete(true)
    }
  }

  fun onLoadError(url: String?, errorCode: CefLoadHandler.ErrorCode?) {
    if (errorCode == CefLoadHandler.ErrorCode.ERR_ABORTED) return
    val target = expectedUrl ?: return
    if (url == target) {
      deferred?.complete(false)
    }
  }
}
