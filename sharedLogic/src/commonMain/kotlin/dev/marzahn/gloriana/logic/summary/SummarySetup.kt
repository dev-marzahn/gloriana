package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.sha256Hex
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.GlobalModelSettings
import dev.marzahn.gloriana.logic.connection.RequestConnectionRead
import dev.marzahn.gloriana.logic.connection.RequestConnections
import dev.marzahn.gloriana.logic.connection.Samplers
import dev.marzahn.gloriana.logic.keys.SealedSecret
import dev.marzahn.gloriana.logic.storage.StoredJson
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlin.io.encoding.Base64
import kotlin.jvm.JvmInline
import kotlin.uuid.Uuid

@Serializable
@JvmInline
value class SummarySetupFingerprint(val sha256: String)

internal class SummarySetup(
  val settings: SummarySettings,
  val connection: RequestConnectionRead?,
  private val globalSamplers: Samplers,
) {
  fun fingerprint(): SummarySetupFingerprint {
    val readable = connection as? RequestConnectionRead.Readable
    val content = FingerprintedSetup(settings, readable?.chosen?.connection?.fingerprinted(), globalSamplers)
    return SummarySetupFingerprint(sha256Hex { write -> write(StoredJson.encodeToString(content).encodeToByteArray()) })
  }
}

internal class SummarySetups(
  private val chats: ChatRepository,
  private val settings: SummarySettingsStore,
  private val connections: RequestConnections,
  private val models: GlobalModelSettings,
) {
  suspend fun of(chat: Chat): SummarySetup {
    val current = settings.current()
    val connectionId = current.summaryConnection.resolve(chat.connectionId)
    return SummarySetup(current, connectionId?.let { connections.read(it) }, models.currentSamplers())
  }

  suspend fun fingerprintFor(chatId: Uuid): SummarySetupFingerprint? =
    chats.chat(chatId).first()?.let { of(it).fingerprint() }
}

@Serializable
private class FingerprintedSetup(
  val settings: SummarySettings,
  val connection: FingerprintedConnection?,
  val globalSamplers: Samplers,
)

@Serializable
private class FingerprintedConnection(
  val id: Uuid,
  val fields: ConnectionFields,
  val sealedKey: String?,
  val sealedHeaders: Map<String, String>,
)

private fun Connection.fingerprinted() = FingerprintedConnection(
  id = id,
  fields = fields,
  sealedKey = key?.base64(),
  sealedHeaders = headers.associate { it.name to it.value.base64() },
)

private fun SealedSecret.base64(): String = Base64.encode(bytes)
