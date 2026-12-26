package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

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

object BlockedJavaScriptGate : JavaScriptGate {
  override suspend fun evaluate(): JavaScriptGateDecision =
    JavaScriptGateDecision(JavaScriptGateStatus.UnsupportedFeatures)
}

suspend fun JavaScriptGate.isAllowedOrFalse(): Boolean = failingAs(false) { evaluate().isAllowed }

fun JavaScriptGate.allowedKeepingLastAnswer(): Flow<StoredValue<Boolean>> =
  StoredReads.values<Boolean>().follow(key = Unit) { flow { emit(isAllowedOrFalse()) } }
