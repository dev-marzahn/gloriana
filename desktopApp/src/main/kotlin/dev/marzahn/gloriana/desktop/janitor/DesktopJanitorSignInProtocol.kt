package dev.marzahn.gloriana.desktop.janitor

import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal fun parsedJsonObject(text: String): JsonObject? = try {
  Json.parseToJsonElement(text) as? JsonObject
} catch (_: SerializationException) {
  null
}

internal class SignInHelperFailure(stackTrace: String) : Exception(stackTrace)

internal object DesktopJanitorSignInProtocol {
  const val LINE_PREFIX: String = "GLORIANA_JANITOR_SIGNIN:"

  private const val PROBLEM_LINE_PREFIX = "GLORIANA_JANITOR_PROBLEM:"
  private const val STATUS_SIGNED_IN = "signed_in"
  private const val STATUS_CANCELLED = "cancelled"
  private const val STATUS_FAILED = "failed"
  private const val REASON_OFFLINE = "offline"
  private const val REASON_UNREADABLE = "unreadable"
  private const val REASON_DISALLOWED_HOST = "disallowed_host"

  fun encode(result: JanitorSignInResult): String {
    val payload = when (result) {
      is JanitorSignInResult.SignedIn -> buildJsonObject {
        put("status", STATUS_SIGNED_IN)
        put("access_token", result.session.accessToken)
        put("expires_at", result.session.expiresAt)
      }
      JanitorSignInResult.Cancelled -> buildJsonObject {
        put("status", STATUS_CANCELLED)
      }
      is JanitorSignInResult.Failed -> buildJsonObject {
        put("status", STATUS_FAILED)
        put(
          "reason",
          when (result.failure) {
            JanitorFailure.DisallowedHost -> REASON_DISALLOWED_HOST
            JanitorFailure.Unreadable -> REASON_UNREADABLE
            else -> REASON_OFFLINE
          },
        )
      }
    }
    return "$LINE_PREFIX$payload"
  }

  fun encodeProblem(messagelessCause: Throwable): String =
    PROBLEM_LINE_PREFIX + buildJsonObject { put("stack", messagelessCause.stackTraceToString()) }

  fun decodeProblems(output: String): List<SignInHelperFailure> = output.lineSequence()
    .map(String::trim)
    .filter { it.startsWith(PROBLEM_LINE_PREFIX) }
    .mapNotNull { parsedJsonObject(it.removePrefix(PROBLEM_LINE_PREFIX)) }
    .mapNotNull { (it["stack"] as? JsonPrimitive)?.contentOrNull }
    .map(::SignInHelperFailure)
    .toList()

  fun decode(output: String): JanitorSignInResult? {
    val root = output.lineSequence()
      .map(String::trim)
      .lastOrNull { it.startsWith(LINE_PREFIX) }
      ?.removePrefix(LINE_PREFIX)
      ?.let(::parsedJsonObject)
    return when ((root?.get("status") as? JsonPrimitive)?.contentOrNull) {
      STATUS_SIGNED_IN -> decodeSignedIn(root)
      STATUS_CANCELLED -> JanitorSignInResult.Cancelled
      STATUS_FAILED -> decodeFailed(root)
      else -> null
    }
  }

  private fun decodeSignedIn(root: JsonObject): JanitorSignInResult? {
    val token = (root["access_token"] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
    val expiresAt = (root["expires_at"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0L }
    return if (token != null && expiresAt != null) {
      JanitorSignInResult.SignedIn(JanitorSession(token, expiresAt))
    } else {
      null
    }
  }

  private fun decodeFailed(root: JsonObject): JanitorSignInResult = when (
    (root["reason"] as? JsonPrimitive)?.contentOrNull
  ) {
    REASON_DISALLOWED_HOST -> JanitorSignInResult.Failed(JanitorFailure.DisallowedHost)
    REASON_UNREADABLE -> JanitorSignInResult.Failed(JanitorFailure.Unreadable)
    else -> JanitorSignInResult.Failed(JanitorFailure.Offline)
  }
}
