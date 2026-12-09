package dev.marzahn.gloriana.ui.rendering.web

import com.jetbrains.cef.JCefAppConfig
import org.cef.CefApp
import org.cef.CefSettings

object DesktopJcefApp {
  private val lock = Any()

  fun start(sandboxDecision: DesktopSandboxPolicy.Decision) {
    acquire(sandboxDecision)
  }

  internal fun acquire(sandboxDecision: DesktopSandboxPolicy.Decision): CefApp =
    synchronized(lock) {
      val app = CefApp.getInstanceIfAny()?.takeUnless { it.isTerminated || it.isShuttingDown }
        ?: createApp(sandboxDecision)
      DesktopJcefStartupWait.awaitInitialized(
        registerListener = { onState -> app.onInitialization { state -> onState(state) } },
        currentState = CefApp::getState,
      )
      app
    }

  fun disposeIfInitialized() {
    synchronized(lock) {
      val existing = try {
        CefApp.getInstanceIfAny()
      } catch (_: LinkageError) {
        null
      }
      if (existing != null && CefApp.getState() == CefApp.CefAppState.INITIALIZED) {
        existing.dispose()
      }
    }
  }

  private fun createApp(sandboxDecision: DesktopSandboxPolicy.Decision): CefApp {
    CefApp.setIsRemoteEnabled(false)
    val config = JCefAppConfig.getInstance()
    val args = (config.appArgsAsList + DesktopJcefConfig.ChromiumArgs).toTypedArray()
    val settings = config.cefSettings.apply {
      windowless_rendering_enabled = true
      persist_session_cookies = false
      cache_path = null
      cookieable_schemes_exclude_defaults = true
      log_severity = CefSettings.LogSeverity.LOGSEVERITY_DISABLE
      no_sandbox = !sandboxDecision.useOsSandbox
    }
    check(CefApp.startup(args)) { "JCEF native startup failed" }
    return CefApp.getInstance(args, settings, null)
  }
}
