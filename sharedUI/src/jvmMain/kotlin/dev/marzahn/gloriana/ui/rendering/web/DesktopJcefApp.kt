package dev.marzahn.gloriana.ui.rendering.web

import com.jetbrains.cef.JCefAppConfig
import org.cef.CefApp
import org.cef.CefSettings

enum class DesktopJcefProfile(
  val chromiumArgs: List<String>,
  val windowlessRendering: Boolean,
) {
  ChatRenderer(
    chromiumArgs = DesktopJcefConfig.ChromiumArgs,
    windowlessRendering = true,
  ),
  SignInHelper(
    chromiumArgs = DesktopJcefConfig.SignInHelperChromiumArgs,
    windowlessRendering = false,
  ),
}

object DesktopJcefApp {
  private val lock = Any()

  fun start(
    sandboxDecision: DesktopSandboxPolicy.Decision,
    profile: DesktopJcefProfile = DesktopJcefProfile.ChatRenderer,
  ) {
    acquire(sandboxDecision, profile)
  }

  fun acquire(
    sandboxDecision: DesktopSandboxPolicy.Decision,
    profile: DesktopJcefProfile = DesktopJcefProfile.ChatRenderer,
  ): CefApp = synchronized(lock) {
    val app = CefApp.getInstanceIfAny()?.takeUnless { it.isTerminated || it.isShuttingDown }
      ?: createApp(sandboxDecision, profile)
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

  internal fun applyProfile(
    settings: CefSettings,
    profile: DesktopJcefProfile,
    sandboxDecision: DesktopSandboxPolicy.Decision,
  ): CefSettings = settings.apply {
    windowless_rendering_enabled = profile.windowlessRendering
    persist_session_cookies = false
    cache_path = null
    if (profile == DesktopJcefProfile.ChatRenderer) {
      cookieable_schemes_exclude_defaults = true
    }
    log_severity = CefSettings.LogSeverity.LOGSEVERITY_DISABLE
    no_sandbox = !sandboxDecision.useOsSandbox
  }

  private fun createApp(
    sandboxDecision: DesktopSandboxPolicy.Decision,
    profile: DesktopJcefProfile,
  ): CefApp {
    CefApp.setIsRemoteEnabled(false)
    val config = JCefAppConfig.getInstance()
    val args = (config.appArgsAsList + profile.chromiumArgs).toTypedArray()
    val settings = applyProfile(config.cefSettings, profile, sandboxDecision)
    check(CefApp.startup(args)) { "JCEF native startup failed" }
    return CefApp.getInstance(args, settings, null)
  }
}
