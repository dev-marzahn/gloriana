package dev.marzahn.gloriana.ui.rendering.pipeline

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

private const val DEFAULT_MAX_CACHE_ENTRIES = 1_024

data class SwipeKey(
  val messageId: Uuid,
  val swipeIndex: Int,
)

data class TierCacheLookup(
  val tier: Tier,
  val fromCache: Boolean,
)

private data class CachedTier(
  val htmlHash: String,
  val tier: Tier,
)

class TierCache(
  private val maxEntries: Int = DEFAULT_MAX_CACHE_ENTRIES,
) {
  init {
    require(maxEntries > 0) { "maxEntries must be positive" }
  }

  private val mutex = Mutex()
  private val entries = LinkedHashMap<SwipeKey, CachedTier>()

  suspend fun getOrClassify(key: SwipeKey, htmlHash: String, classify: () -> Tier): TierCacheLookup =
    mutex.withLock {
      val cached = touch(key)
      if (cached != null && cached.htmlHash == htmlHash) {
        TierCacheLookup(tier = cached.tier, fromCache = true)
      } else {
        val computed = classify()
        putLocked(key, CachedTier(htmlHash = htmlHash, tier = computed))
        TierCacheLookup(tier = computed, fromCache = false)
      }
    }

  private fun touch(key: SwipeKey): CachedTier? {
    val existing = entries.remove(key) ?: return null
    entries[key] = existing
    return existing
  }

  private fun putLocked(key: SwipeKey, value: CachedTier) {
    entries.remove(key)
    entries[key] = value
    if (entries.size > maxEntries) {
      val eldest = entries.keys.firstOrNull()
      if (eldest != null) entries.remove(eldest)
    }
  }
}
