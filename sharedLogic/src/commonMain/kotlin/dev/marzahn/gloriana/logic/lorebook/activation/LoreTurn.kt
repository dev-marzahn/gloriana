package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.LorebookTimedState
import kotlin.random.Random

private val LORE_STREAM: Long = "lore".fold(0L) { stream, char -> stream shl Byte.SIZE_BITS or char.code.toLong() }

class LoreTurn internal constructor(
  val generationType: GenerationType,
  val chatLength: Int,
  val seed: Long,
  val timedState: List<LorebookTimedState>,
  val cast: ChatCast,
) {
  internal fun draws(): Random = Random(seed xor LORE_STREAM)

  companion object {
    fun of(
      history: List<ChatMessage>,
      generationType: GenerationType,
      seed: Long,
      timedState: List<LorebookTimedState>,
      cast: ChatCast,
    ): LoreTurn = LoreTurn(generationType, history.visible().size, seed, timedState, cast)
  }
}
