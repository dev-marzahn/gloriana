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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

internal val DEFAULT_DEVTOOLS_TIMEOUT: Duration = 5.seconds
internal val DEFAULT_DEVTOOLS_ATTEMPT_TIMEOUT: Duration = 2.seconds
internal const val MAX_IDEMPOTENT_DEVTOOLS_ATTEMPTS: Int = 3

internal typealias DevToolsDispatch = () -> CompletableFuture<String>?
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

internal suspend fun DesktopWebRenderer.executeIdempotentDevToolsCall(
  call: IdempotentDevToolsCall,
  attemptTimeout: Duration = devToolsTimeout,
): String = awaitIdempotentDevToolsResult(call, attemptTimeout) { dispatched ->
  executeDevToolsMethod(dispatched.method, dispatched.params)
}

internal suspend fun DesktopWebRenderer.evaluateIdempotentString(
  expression: String,
  attemptTimeout: Duration = devToolsTimeout,
  awaitPromise: Boolean = false,
): String? = parseEvalStringValue(
  executeIdempotentDevToolsCall(
    IdempotentDevToolsCall("Runtime.evaluate", runtimeEvaluateParams(expression, awaitPromise)),
    attemptTimeout,
  ),
)

internal suspend fun DesktopWebRenderer.evaluateOnceInPageOrNull(script: String): String? = failingAs(null) {
  val answerKeptInPage = "((window.glorianaAnswers ??= {})['${Uuid.random()}'] ??= [($script)])[0]"
  val call = IdempotentDevToolsCall("Runtime.evaluate", runtimeEvaluateParams(answerKeptInPage, awaitPromise = false))
  val answer = withTimeoutOrNull(devToolsTimeout) {
    executeIdempotentDevToolsCall(call, attemptTimeout = DEFAULT_DEVTOOLS_ATTEMPT_TIMEOUT)
  } ?: throw LostDevToolsResultException(call.method, MAX_IDEMPOTENT_DEVTOOLS_ATTEMPTS)
  parseEvalStringValue(answer)
}

internal suspend fun DesktopWebRenderer.evaluateStringOnceOrNull(
  expression: String,
  timeout: Duration = devToolsTimeout,
): String? = evaluateSingleOrNull(timeout) {
  executeDevToolsMethod(
    "Runtime.evaluate",
    runtimeEvaluateParams(expression, awaitPromise = false),
  )
}

internal suspend fun evaluateSingleOrNull(
  timeout: Duration = DEFAULT_DEVTOOLS_TIMEOUT,
  dispatch: DevToolsDispatch,
): String? = failingAs(null) {
  parseEvalStringValue(awaitSingleDevToolsResult("Runtime.evaluate", timeout, dispatch))
}

private fun runtimeEvaluateParams(expression: String, awaitPromise: Boolean): String = buildJsonObject {
  put("expression", expression)
  put("returnByValue", true)
  if (awaitPromise) put("awaitPromise", true)
}.toString()

internal suspend fun awaitSingleDevToolsResult(
  method: String,
  timeout: Duration = DEFAULT_DEVTOOLS_TIMEOUT,
  dispatch: DevToolsDispatch,
): String = awaitDispatchedDevToolsResult(method, timeout, maxAttempts = 1, dispatch = dispatch)

internal suspend fun awaitIdempotentDevToolsResult(
  call: IdempotentDevToolsCall,
  attemptTimeout: Duration = DEFAULT_DEVTOOLS_TIMEOUT,
  maxAttempts: Int = MAX_IDEMPOTENT_DEVTOOLS_ATTEMPTS,
  dispatch: IdempotentDevToolsDispatch,
): String = awaitDispatchedDevToolsResult(call.method, attemptTimeout, maxAttempts) { dispatch(call) }

private suspend fun awaitDispatchedDevToolsResult(
  method: String,
  attemptTimeout: Duration,
  maxAttempts: Int,
  dispatch: DevToolsDispatch,
): String {
  require(maxAttempts > 0) { "maxAttempts must be positive" }
  require(attemptTimeout > Duration.ZERO) { "attemptTimeout must be positive" }
  val settled = CompletableDeferred<DevToolsAttempt>()
  repeat(maxAttempts) {
    val future = checkNotNull(dispatch()) { "DevTools client unavailable for $method" }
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
  throw LostDevToolsResultException(method, maxAttempts)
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
