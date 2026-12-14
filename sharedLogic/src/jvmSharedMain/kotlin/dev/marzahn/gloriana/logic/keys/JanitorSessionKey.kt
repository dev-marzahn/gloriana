package dev.marzahn.gloriana.logic.keys

import com.google.crypto.tink.Aead
import dev.marzahn.gloriana.logic.json.asString
import dev.marzahn.gloriana.logic.json.parsedObject
import dev.marzahn.gloriana.logic.storage.createDirectoriesDurably
import dev.marzahn.gloriana.logic.storage.writeAtomically
import dev.marzahn.gloriana.logic.text.parsedOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64

internal const val JANITOR_KEY_FILE = "janitor-key.json"
internal const val JANITOR_SESSION_FILE = "janitor-session.json"
private const val WRAPPED_KEY_FIELD = "key"
private const val CIPHERTEXT_FIELD = "ciphertext"
private val JANITOR_KEY_AAD = "janitor-session-key".encodeToByteArray()

internal class JanitorSessionKey(
  private val keyPath: Path,
  private val sessionPath: Path,
) {
  private var opened: Aead? = null

  fun holdsAny(): Boolean = Files.isRegularFile(keyPath)

  fun hasStoredSession(): Boolean = Files.isRegularFile(keyPath) && Files.isRegularFile(sessionPath)

  fun find(keyset: Aead): Aead? = opened ?: unwrapped(readBase64Field(keyPath, WRAPPED_KEY_FIELD), keyset)

  fun findOrMake(keyset: Aead): Aead =
    opened ?: unwrapped(readBase64Field(keyPath, WRAPPED_KEY_FIELD), keyset) ?: make(keyset)

  fun writeSession(ciphertext: ByteArray) = writeBase64Field(sessionPath, CIPHERTEXT_FIELD, ciphertext)

  fun readSession(): ByteArray? = readBase64Field(sessionPath, CIPHERTEXT_FIELD)

  fun deleteSession() {
    Files.deleteIfExists(sessionPath)
  }

  fun eraseAll() {
    opened = null
    Files.deleteIfExists(keyPath)
    Files.deleteIfExists(sessionPath)
  }

  fun sweepOrphanedSession() {
    if (!Files.isRegularFile(keyPath)) {
      opened = null
      Files.deleteIfExists(sessionPath)
    }
  }

  private fun unwrapped(wrapped: ByteArray?, keyset: Aead): Aead? =
    wrapped
      ?.let { Keysets.unwrap(it, keyset, JANITOR_KEY_AAD) }
      ?.let(Keysets::aead)
      ?.also { opened = it }

  private fun make(keyset: Aead): Aead {
    val dataKey = Keysets.newAes256Gcm()
    val wrapped = Keysets.wrap(dataKey, keyset, JANITOR_KEY_AAD)
    writeBase64Field(keyPath, WRAPPED_KEY_FIELD, wrapped)
    return Keysets.aead(dataKey).also { opened = it }
  }
}

private fun readBase64Field(path: Path, field: String): ByteArray? = path
  .takeIf(Files::isRegularFile)
  ?.let { parsedObject(Files.readAllBytes(it).decodeToString()) }
  ?.get(field)
  ?.asString()
  ?.let { encoded -> parsedOrNull { Base64.getDecoder().decode(encoded) } }

private fun writeBase64Field(path: Path, field: String, bytes: ByteArray) {
  val payload = JsonObject(
    mapOf(field to JsonPrimitive(Base64.getEncoder().encodeToString(bytes))),
  )
  path.parent.createDirectoriesDurably()
  path.writeAtomically { it.write(payload.toString().encodeToByteArray()) }
}
