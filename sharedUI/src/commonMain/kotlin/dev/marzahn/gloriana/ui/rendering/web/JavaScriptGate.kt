package dev.marzahn.gloriana.ui.rendering.web

enum class JavaScriptGateStatus {
  Allowed,
  UnsupportedFeatures,
  VersionTooOld,
  ProbeFailed,
}

data class JavaScriptGateDecision(val status: JavaScriptGateStatus) {
  val isAllowed: Boolean get() = status == JavaScriptGateStatus.Allowed

  fun allowsJavaScript(requested: Boolean): Boolean = requested && isAllowed
}

interface JavaScriptGate {
  suspend fun evaluate(): JavaScriptGateDecision
}
