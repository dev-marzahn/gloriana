package dev.marzahn.gloriana.ui.rendering.pipeline

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val DEFAULT_REMEMBERED_RENDERS = 256

data class RenderInputs(
  val swipe: MessageSwipe,
  val chat: Chat,
  val override: RenderingTier?,
  val regexSets: List<RegexSet>,
)

internal class RecentRenders(private val capacity: Int = DEFAULT_REMEMBERED_RENDERS) {
  init {
    require(capacity > 0) { "capacity must be positive" }
  }

  private val mutex = Mutex()
  private val renders = LinkedHashMap<RenderInputs, RenderedMessage>()

  fun ofNow(inputs: RenderInputs): RenderedMessage? {
    if (!mutex.tryLock()) return null
    return try {
      renders[inputs]
    } finally {
      mutex.unlock()
    }
  }

  suspend fun keep(inputs: RenderInputs, rendered: RenderedMessage) = mutex.withLock {
    renders.remove(inputs)
    renders[inputs] = rendered
    if (renders.size > capacity) renders.remove(renders.keys.first())
  }
}
