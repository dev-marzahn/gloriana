package dev.marzahn.gloriana.ui.rendering.web

import org.cef.CefApp
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val DEFAULT_JCEF_INIT_TIMEOUT: Duration = 10.seconds

internal object DesktopJcefStartupWait {
  fun awaitInitialized(
    registerListener: ((CefApp.CefAppState) -> Unit) -> Unit,
    currentState: () -> CefApp.CefAppState,
    timeout: Duration = DEFAULT_JCEF_INIT_TIMEOUT,
  ) {
    if (currentState() == CefApp.CefAppState.INITIALIZED) return
    val ready = CountDownLatch(1)
    val notifiedState = AtomicReference<CefApp.CefAppState?>(null)
    registerListener { state ->
      notifiedState.set(state)
      ready.countDown()
    }
    val completed = ready.await(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
    val finalState = notifiedState.get() ?: currentState()
    check(completed && finalState == CefApp.CefAppState.INITIALIZED) {
      if (completed) {
        "JCEF initialization failed: state=$finalState"
      } else {
        "Timed out waiting for JCEF initialization: state=$finalState"
      }
    }
  }
}
