package dev.marzahn.gloriana.android.janitor

import android.webkit.CookieManager
import android.webkit.WebStorage
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.janitor.signin.JanitorWebStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

internal class AndroidJanitorWebStorage : JanitorWebStorage {
  override suspend fun clear() {
    withContext(Dispatchers.Main.immediate) {
      clearAndroidWebViewStorage()
    }
  }
}

internal suspend fun clearAndroidWebViewStorage() {
  fallingBackTo(Unit) { WebStorage.getInstance().deleteAllData() }
  failingAs(Unit) {
    val cookies = CookieManager.getInstance()
    suspendCancellableCoroutine<Unit> { continuation ->
      cookies.removeAllCookies {
        if (continuation.isActive) continuation.resume(Unit)
      }
    }
    cookies.flush()
  }
}
