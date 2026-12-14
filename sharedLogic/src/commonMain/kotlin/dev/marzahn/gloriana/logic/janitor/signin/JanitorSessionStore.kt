package dev.marzahn.gloriana.logic.janitor.signin

import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.JanitorSessionLookup
import dev.marzahn.gloriana.logic.janitor.JanitorSessionProvider
import dev.marzahn.gloriana.logic.janitor.janitorJson
import dev.marzahn.gloriana.logic.keys.KeyFileResult
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import dev.marzahn.gloriana.logic.keys.OpenResult
import dev.marzahn.gloriana.logic.keys.SessionSaveResult
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

sealed interface JanitorSessionSaveResult {
  data object Saved : JanitorSessionSaveResult

  data object NeedsPassphrase : JanitorSessionSaveResult

  data object KeysLocked : JanitorSessionSaveResult

  data object KeychainUnavailable : JanitorSessionSaveResult

  data object KeysUnreadable : JanitorSessionSaveResult

  data object WriteFailed : JanitorSessionSaveResult
}

@Serializable
private data class StoredJanitorSessionPayload(
  @SerialName("access_token") val accessToken: String,
  @SerialName("expires_at") val expiresAt: Long,
)

class JanitorSessionStore(
  private val vault: KeyVault,
) : JanitorSessionProvider {
  suspend fun hasStoredSession(): Boolean = vault.janitorSession.hasStoredSession()

  suspend fun save(session: JanitorSession): JanitorSessionSaveResult {
    val payload = janitorJson.encodeToString(
      StoredJanitorSessionPayload.serializer(),
      StoredJanitorSessionPayload(session.accessToken, session.expiresAt),
    )
    return when (val saved = vault.janitorSession.save(payload)) {
      SessionSaveResult.Saved -> JanitorSessionSaveResult.Saved
      SessionSaveResult.NeedsPassphrase -> JanitorSessionSaveResult.NeedsPassphrase
      SessionSaveResult.WriteFailed -> JanitorSessionSaveResult.WriteFailed
      is SessionSaveResult.Blocked -> saved.why.toSaveResult()
    }
  }

  override suspend fun current(): JanitorSessionLookup = when (val opened = vault.janitorSession.load()) {
    is OpenResult.Opened -> decodeSession(opened.value)
    OpenResult.Missing -> JanitorSessionLookup.SignedOut
    is OpenResult.Blocked -> when (opened.why) {
      KeysBlocked.Locked -> JanitorSessionLookup.KeysLocked
      KeysBlocked.Unavailable, KeysBlocked.Unreadable -> JanitorSessionLookup.KeysUnavailable
    }
  }

  suspend fun clear(): KeyFileResult = vault.janitorSession.erase()

  private suspend fun decodeSession(raw: String): JanitorSessionLookup {
    val parsed = runCatching {
      janitorJson.decodeFromString(StoredJanitorSessionPayload.serializer(), raw)
    }.getOrNull()
    return if (parsed != null && parsed.accessToken.isNotBlank() && parsed.expiresAt > 0L) {
      JanitorSessionLookup.SignedIn(JanitorSession(parsed.accessToken, parsed.expiresAt))
    } else {
      vault.janitorSession.erase()
      JanitorSessionLookup.SignedOut
    }
  }
}

private fun KeysBlocked.toSaveResult(): JanitorSessionSaveResult = when (this) {
  KeysBlocked.Locked -> JanitorSessionSaveResult.KeysLocked
  KeysBlocked.Unavailable -> JanitorSessionSaveResult.KeychainUnavailable
  KeysBlocked.Unreadable -> JanitorSessionSaveResult.KeysUnreadable
}
