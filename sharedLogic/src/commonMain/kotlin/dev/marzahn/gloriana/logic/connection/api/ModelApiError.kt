package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.HeldSecrets
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import io.ktor.http.HttpStatusCode

sealed interface ModelApiError {
  data object Unreachable : ModelApiError

  data object Timeout : ModelApiError

  sealed interface WithBody : ModelApiError {
    val said: HostErrorBody
    val body: String get() = said.text
    val hostMessage: String? get() = said.message
  }

  data class KeyRejected(val status: Int, override val said: HostErrorBody) : WithBody

  data class RateLimited(override val said: HostErrorBody, val retryAfterSeconds: Long?) : WithBody

  data class HostError(val status: Int?, override val said: HostErrorBody) : WithBody

  data object PlainHttpToPublicHost : ModelApiError

  data object LocalNetworkDenied : ModelApiError

  data object BadAddress : ModelApiError

  data object BadHeader : ModelApiError

  data object StreamNotBoolean : ModelApiError

  data object Unexpected : ModelApiError

  data class KeysMissing(val held: HeldSecrets) : ModelApiError

  data class KeysNotOpened(val why: KeysBlocked, val held: HeldSecrets) : ModelApiError
}

data class HostErrorBody(val text: String, val message: String?)

internal fun statusError(status: HttpStatusCode, said: HostErrorBody, retryAfter: String?): ModelApiError =
  when (status) {
    HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden -> ModelApiError.KeyRejected(status.value, said)
    HttpStatusCode.TooManyRequests -> ModelApiError.RateLimited(said, retryAfterSeconds(retryAfter))
    else -> ModelApiError.HostError(status.value, said)
  }

internal fun Scrubber.errorSaidIn(text: String): ModelApiError = ModelApiError.HostError(status = null, errorBody(text))

private fun retryAfterSeconds(retryAfter: String?): Long? = retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
