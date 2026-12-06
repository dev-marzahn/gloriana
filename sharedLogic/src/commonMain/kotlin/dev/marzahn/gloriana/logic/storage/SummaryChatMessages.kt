package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

data class CoveredMessageSnapshot(
  val id: Uuid,
  val position: Long,
  val hidden: Boolean,
  val swipeIndex: Int,
  val text: String,
)

fun interface SummaryChatMessages {
  suspend fun inRange(chatId: Uuid, firstPosition: Long, lastPosition: Long): List<CoveredMessageSnapshot>
}
