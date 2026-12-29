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

internal val LIVE_PAGE_ANSWER_LIMIT: Duration = 5.seconds
private val DEFAULT_ANSWER_LIMIT: Duration = 15.seconds
private val ASK_AGAIN_AFTER: Duration = 500.milliseconds
internal val ASK_SLOW_WORK_AGAIN_AFTER: Duration = 2.seconds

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
  private val livePageAnswerLimit: Duration = LIVE_PAGE_ANSWER_LIMIT,
  private val dispatch: IdempotentDevToolsDispatch,
) {
  suspend fun executeIdempotentCall(
    call: IdempotentDevToolsCall,
    limit: Duration = DEFAULT_ANSWER_LIMIT,
    askAgainAfter: Duration = ASK_AGAIN_AFTER,
  ): String = awaitIdempotentDevToolsResult(call, limit, askAgainAfter, dispatch)

  suspend fun evaluateIdempotentString(
    expression: String,
    limit: Duration = DEFAULT_ANSWER_LIMIT,
    askAgainAfter: Duration = ASK_AGAIN_AFTER,
    awaitPromise: Boolean = false,
  ): String? = parseEvalStringValue(
    executeIdempotentCall(
      IdempotentDevToolsCall("Runtime.evaluate", runtimeEvaluateParams(expression, awaitPromise)),
      limit,
      askAgainAfter,
    ),
  )

  suspend fun evaluateOnceInPageOrNull(script: String): String? =
    askLivePageOrNull("((window.glorianaAnswers ??= {})['${Uuid.random()}'] ??= [($script)])[0]")

  suspend fun askLivePageOrNull(script: String): String? = failingAs(null) {
    evaluateIdempotentString(script, limit = livePageAnswerLimit)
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
  limit: Duration,
  askAgainAfter: Duration,
  dispatch: IdempotentDevToolsDispatch,
): String {
  require(limit > Duration.ZERO) { "limit must be positive" }
  require(askAgainAfter > Duration.ZERO) { "askAgainAfter must be positive" }
  val settled = CompletableDeferred<DevToolsAttempt>()
  val attempts = ceil(limit / askAgainAfter).toInt()
  repeat(attempts) {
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
    when (val attempt = withTimeoutOrNull(limit / attempts) { settled.await() } ?: DevToolsAttempt.Lost) {
      is DevToolsAttempt.Settled -> return attempt.value
      is DevToolsAttempt.Failed -> throw attempt.error
      DevToolsAttempt.Lost -> Unit
    }
  }
  throw LostDevToolsResultException(call.method, attempts)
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
