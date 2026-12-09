package dev.marzahn.gloriana.ui.rendering.web

import com.jetbrains.cef.JCefAppConfig
import org.cef.CefApp
import org.cef.CefSettings

object DesktopJcefApp {
  private val lock = Any()

  internal fun acquire(sandboxDecision: DesktopSandboxPolicy.Decision): CefApp =
    synchronized(lock) {
      CefApp.getInstanceIfAny()?.let { existing ->
        if (!existing.isTerminated && !existing.isShuttingDown) {
          return@synchronized existing
        }
      }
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
      CefApp.getInstance(args, settings, null)
    }

  fun disposeIfInitialized() {
    synchronized(lock) {
      val existing = try {
        CefApp.getInstanceIfAny()
      } catch (_: LinkageError) {
        null
      }
      if (existing != null && !existing.isTerminated && !existing.isShuttingDown) {
        existing.dispose()
      }
    }
  }
}
