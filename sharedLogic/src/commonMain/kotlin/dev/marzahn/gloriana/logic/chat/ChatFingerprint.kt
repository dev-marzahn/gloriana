package dev.marzahn.gloriana.logic.chat

import kotlin.uuid.Uuid

internal expect fun sha256Hex(feed: (write: (ByteArray) -> Unit) -> Unit): String

internal data class ChatImportFingerprint(val sha256: String)

internal fun chatFingerprint(
  title: String,
  characterIds: List<Uuid>,
  messages: List<ChatFingerprintMessage>,
): ChatImportFingerprint = ChatImportFingerprint(
  sha256Hex { write ->
    writeField(write, title)
    writeInt(write, characterIds.size)
    characterIds.forEach { writeField(write, it.toString()) }
    writeInt(write, messages.size)
    messages.forEach { message ->
      writeInt(write, message.role.ordinal)
      writeField(write, message.speakingCharacterId?.toString().orEmpty())
      write(byteArrayOf(if (message.hidden) 1 else 0))
      writeField(write, message.text)
      writeField(write, message.reasoning)
    }
  },
)

internal fun ImportedChat.fingerprint(): ChatImportFingerprint = chatFingerprint(
  title = title,
  characterIds = characterIds,
  messages = messages.map { message ->
    val shown = message.swipes[message.shownSwipe]
    ChatFingerprintMessage(message.role, message.speakingCharacterId, message.hidden, shown.text, shown.reasoning)
  },
)

internal class ChatFingerprintMessage(
  val role: MessageRole,
  val speakingCharacterId: Uuid?,
  val hidden: Boolean,
  val text: String,
  val reasoning: String,
)

private fun writeField(write: (ByteArray) -> Unit, value: String) {
  val bytes = value.encodeToByteArray()
  writeInt(write, bytes.size)
  write(bytes)
}

private const val SHIFT_24 = 24
private const val SHIFT_16 = 16
private const val SHIFT_8 = 8

private fun writeInt(write: (ByteArray) -> Unit, value: Int) {
  write(
    byteArrayOf(
      (value ushr SHIFT_24).toByte(),
      (value ushr SHIFT_16).toByte(),
      (value ushr SHIFT_8).toByte(),
      value.toByte(),
    ),
  )
}
