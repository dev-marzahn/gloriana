package dev.marzahn.gloriana.logic.chat

import java.security.MessageDigest

internal actual fun sha256Hex(feed: (write: (ByteArray) -> Unit) -> Unit): String {
  val digest = MessageDigest.getInstance("SHA-256")
  feed { bytes -> digest.update(bytes) }
  return digest.digest().toHexString()
}
