package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.app.failingAs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

internal val DEFAULT_DEVTOOLS_TIMEOUT: Duration = 5.seconds
internal val DEFAULT_DEVTOOLS_ATTEMPT_TIMEOUT: Duration = 2.seconds
private val LIVE_PAGE_ATTEMPT_TIMEOUT: Duration = 500.milliseconds
internal const val MAX_IDEMPOTENT_DEVTOOLS_ATTEMPTS: Int = 3

internal typealias IdempotentDevToolsDispatch = (IdempotentDevToolsCall) -> CompletableFuture<String>?

internal data class IdempotentDevToolsCall(
  val method: String,
  val params: String? = null,
)

internal class LostDevToolsResultException(
  val method: String,
  val lostAttempts: Int,
) : IllegalStateException("DevTools method $method lost $lostAttempts results before completing")

private sealed interface DevToolsAttempt {
  data class Settled(val value: String) : DevToolsAttempt

  data class Failed(val error: Throwable) : DevToolsAttempt

  data object Lost : DevToolsAttempt
}

internal class DesktopDevTools(
  private val timeout: Duration = DEFAULT_DEVTOOLS_TIMEOUT,
  private val dispatch: IdempotentDevToolsDispatch,
) {
  suspend fun executeIdempotentCall(
    call: IdempotentDevToolsCall,
    attemptTimeout: Duration = timeout,
    maxAttempts: Int = MAX_IDEMPOTENT_DEVTOOLS_ATTEMPTS,
  ): String = awaitIdempotentDevToolsResult(call, attemptTimeout, maxAttempts, dispatch)

  suspend fun evaluateIdempotentString(
    expression: String,
    attemptTimeout: Duration = timeout,
    awaitPromise: Boolean = false,
  ): String? = parseEvalStringValue(
    executeIdempotentCall(
      IdempotentDevToolsCall("Runtime.evaluate", runtimeEvaluateParams(expression, awaitPromise)),
      attemptTimeout,
    ),
  )

  suspend fun evaluateOnceInPageOrNull(script: String): String? =
    askLivePageOrNull("((window.glorianaAnswers ??= {})['${Uuid.random()}'] ??= [($script)])[0]")

  suspend fun askLivePageOrNull(script: String): String? = failingAs(null) {
    val attemptTimeout = minOf(LIVE_PAGE_ATTEMPT_TIMEOUT, timeout)
    val answer = executeIdempotentCall(
      call = IdempotentDevToolsCall("Runtime.evaluate", runtimeEvaluateParams(script, awaitPromise = false)),
      attemptTimeout = attemptTimeout,
      maxAttempts = ceil(timeout / attemptTimeout).toInt(),
    )
    parseEvalStringValue(answer)
  }

  suspend fun contentHeightCss(): Int {
    val metrics = executeIdempotentCall(IdempotentDevToolsCall("Page.getLayoutMetrics"))
    return DesktopJcefConfig.parseLayoutMetricsHeightCss(metrics)
  }
}

private fun runtimeEvaluateParams(expression: String, awaitPromise: Boolean): String = buildJsonObject {
  put("expression", expression)
  put("returnByValue", true)
  if (awaitPromise) put("awaitPromise", true)
}.toString()

internal suspend fun awaitIdempotentDevToolsResult(
  call: IdempotentDevToolsCall,
  attemptTimeout: Duration = DEFAULT_DEVTOOLS_TIMEOUT,
  maxAttempts: Int = MAX_IDEMPOTENT_DEVTOOLS_ATTEMPTS,
  dispatch: IdempotentDevToolsDispatch,
): String {
  require(maxAttempts > 0) { "maxAttempts must be positive" }
  require(attemptTimeout > Duration.ZERO) { "attemptTimeout must be positive" }
  val settled = CompletableDeferred<DevToolsAttempt>()
  repeat(maxAttempts) {
    val future = checkNotNull(dispatch(call)) { "DevTools client unavailable for ${call.method}" }
    future.whenComplete { value, error ->
      when {
        error != null -> settled.complete(DevToolsAttempt.Failed(unwrapCompletionException(error)))
        value != null -> settled.complete(DevToolsAttempt.Settled(value))
        else -> settled.complete(
          DevToolsAttempt.Failed(IllegalStateException("DevTools method completed with null result")),
        )
      }
    }
    when (val attempt = withTimeoutOrNull(attemptTimeout) { settled.await() } ?: DevToolsAttempt.Lost) {
      is DevToolsAttempt.Settled -> return attempt.value
      is DevToolsAttempt.Failed -> throw attempt.error
      DevToolsAttempt.Lost -> Unit
    }
  }
  throw LostDevToolsResultException(call.method, maxAttempts)
}

private fun unwrapCompletionException(error: Throwable): Throwable =
  generateSequence(error) { (it as? CompletionException)?.cause }.last()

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
