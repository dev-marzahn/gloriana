package dev.marzahn.gloriana.logic.tokens

import java.security.MessageDigest
import kotlin.io.encoding.Base64

internal data class CountKey(val textHash: String, val encoding: TokenEncoding) {
  companion object {
    fun of(text: String, encoding: TokenEncoding): CountKey =
      CountKey(Base64.encode(MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray())), encoding)
  }
}

internal class CountCache(private val capacity: Int) {
  private val counts = object : LinkedHashMap<CountKey, Int>(capacity, LOAD_FACTOR, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CountKey, Int>): Boolean = size > capacity
  }

  fun getOrPut(key: CountKey, count: () -> Int): Int =
    synchronized(counts) { counts[key] } ?: count().also { counted -> synchronized(counts) { counts[key] = counted } }

  private companion object {
    const val LOAD_FACTOR = 0.75f
  }
}
