package dev.marzahn.gloriana.ui.rendering.web

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.cef.browser.CefBrowser
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal val DEFAULT_DEVTOOLS_TIMEOUT: Duration = 5.seconds
internal val DEFAULT_DEVTOOLS_ATTEMPT_TIMEOUT: Duration = 2.seconds
internal val DEFAULT_DEVTOOLS_ERROR_BACKOFF: Duration = 100.milliseconds

internal suspend fun CefBrowser.executeDevToolsMethod(
  method: String,
  params: String? = null,
  timeout: Duration = DEFAULT_DEVTOOLS_TIMEOUT,
): String? = awaitDevToolsResult(totalTimeout = timeout) {
  devToolsClient?.executeDevToolsMethod(method, params)
}

internal suspend fun DesktopWebRenderer.evaluateString(
  expression: String,
  timeout: Duration = DEFAULT_DEVTOOLS_TIMEOUT,
  awaitPromise: Boolean = false,
): String? {
  val params = buildJsonObject {
    put("expression", expression)
    put("returnByValue", true)
    if (awaitPromise) put("awaitPromise", true)
  }.toString()
  val raw = browser.executeDevToolsMethod("Runtime.evaluate", params, timeout)
  return parseEvalStringValue(raw)
}

internal suspend fun awaitDevToolsResult(
  totalTimeout: Duration,
  attemptTimeout: Duration = DEFAULT_DEVTOOLS_ATTEMPT_TIMEOUT,
  errorBackoff: Duration = DEFAULT_DEVTOOLS_ERROR_BACKOFF,
  invoke: () -> CompletableFuture<String>?,
): String? {
  if (totalTimeout <= Duration.ZERO) return null
  return withTimeoutOrNull(totalTimeout) {
    val winner = CompletableDeferred<String>()
    while (!winner.isCompleted) {
      val future = invoke()
      if (future == null) {
        withTimeoutOrNull(errorBackoff) { winner.await() }
        continue
      }
      val attemptFailed = CompletableDeferred<Unit>()
      future.whenComplete { value, error ->
        if (error == null && value != null) {
          winner.complete(value)
        } else {
          attemptFailed.complete(Unit)
        }
      }
      val settled = withTimeoutOrNull(attemptTimeout) {
        select<Boolean> {
          winner.onAwait { true }
          attemptFailed.onAwait { false }
        }
      }
      if (settled == true) {
        return@withTimeoutOrNull winner.await()
      }
      if (settled == false) {
        withTimeoutOrNull(errorBackoff) { winner.await() }
      }
    }
    winner.await()
  }
}

internal fun parseEvalStringValue(rawJson: String?): String? {
  if (rawJson.isNullOrBlank()) return null
  return try {
    Json.parseToJsonElement(rawJson)
      .jsonObject["result"]
      ?.jsonObject
      ?.get("value")
      ?.jsonPrimitive
      ?.content
  } catch (_: IllegalArgumentException) {
    null
  }
}
