package dev.marzahn.gloriana.ui.rendering.web

import org.cef.CefApp

object DesktopSandboxPolicy {
  private val arm64Arches = setOf("aarch64", "arm64")

  data class Decision(
    val useOsSandbox: Boolean,
    val gateDecision: JavaScriptGateDecision,
  )

  fun resolveForInProcessApp(): Decision {
    disableRemoteSafely()
    return evaluate(
      osName = System.getProperty("os.name").orEmpty(),
      osArch = System.getProperty("os.arch").orEmpty(),
      jpackageAppPath = System.getProperty("jpackage.app-path"),
      javaHome = System.getProperty("java.home"),
      remoteEnabled = isRemoteEnabledSafely(),
    )
  }

  fun evaluate(
    osName: String,
    osArch: String,
    jpackageAppPath: String?,
    javaHome: String?,
    remoteEnabled: Boolean,
  ): Decision {
    val isMac = osName.lowercase().contains("mac")
    val isArm64 = osArch.lowercase() in arm64Arches
    val isPackagedMacApp = isPackagedMacAppBundle(jpackageAppPath, javaHome)
    val sandboxed = isMac && isArm64 && isPackagedMacApp && !remoteEnabled
    val status = if (sandboxed) {
      JavaScriptGateStatus.Allowed
    } else {
      JavaScriptGateStatus.UnsupportedFeatures
    }
    return Decision(
      useOsSandbox = sandboxed,
      gateDecision = JavaScriptGateDecision(status),
    )
  }

  internal fun isPackagedMacAppBundle(jpackageAppPath: String?, javaHome: String?): Boolean {
    val appPath = jpackageAppPath?.replace('\\', '/').orEmpty()
    if (appPath.contains(".app/Contents/MacOS/")) return true
    val home = javaHome?.replace('\\', '/').orEmpty()
    return home.contains(".app/Contents/runtime/Contents/Home")
  }

  private fun disableRemoteSafely() {
    try {
      CefApp.setIsRemoteEnabled(false)
    } catch (_: LinkageError) {
      return
    }
  }

  private fun isRemoteEnabledSafely(): Boolean = try {
    CefApp.isRemoteEnabled()
  } catch (_: LinkageError) {
    false
  }
}

fun interface DesktopSandbox {
  fun decision(): DesktopSandboxPolicy.Decision
}

class DesktopJavaScriptGate(
  private val decision: DesktopSandboxPolicy.Decision = DesktopSandboxPolicy.resolveForInProcessApp(),
) : JavaScriptGate {
  override suspend fun evaluate(): JavaScriptGateDecision = decision.gateDecision
}
