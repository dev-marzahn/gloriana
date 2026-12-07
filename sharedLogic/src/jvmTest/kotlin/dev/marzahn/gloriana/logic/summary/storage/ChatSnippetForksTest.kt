package dev.marzahn.gloriana.logic.summary.storage

import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class ChatSnippetForksTest {
  @Test
  fun maxCoveredPositionsHandlesRowsInReverseLayerOrder() {
    val chatId = UuidV7IdFactory.newId()
    val l0aId = UuidV7IdFactory.newId()
    val l0bId = UuidV7IdFactory.newId()
    val l0cId = UuidV7IdFactory.newId()
    val l1aId = UuidV7IdFactory.newId()
    val l1bId = UuidV7IdFactory.newId()
    val l2Id = UuidV7IdFactory.newId()

    val reversed = listOf(
      snippet(l2Id, chatId, layer = 2, position = 0, range = null, coveredBy = null),
      snippet(l1bId, chatId, layer = 1, position = 1, range = null, coveredBy = l2Id),
      snippet(l1aId, chatId, layer = 1, position = 0, range = null, coveredBy = l2Id),
      snippet(l0cId, chatId, layer = 0, position = 2, range = 6L..8L, coveredBy = l1bId),
      snippet(l0bId, chatId, layer = 0, position = 1, range = 3L..5L, coveredBy = l1aId),
      snippet(l0aId, chatId, layer = 0, position = 0, range = 0L..2L, coveredBy = l1aId),
    )

    assertEquals(
      mapOf(
        l0aId to 2L,
        l0bId to 5L,
        l0cId to 8L,
        l1aId to 5L,
        l1bId to 8L,
        l2Id to 8L,
      ),
      maxCoveredPositions(reversed),
    )
  }

  private fun snippet(
    id: Uuid,
    chatId: Uuid,
    layer: Int,
    position: Long,
    range: LongRange?,
    coveredBy: Uuid?,
  ) = SnippetEntity(
    id = id,
    chatId = chatId,
    layer = layer,
    position = position,
    text = "L$layer-$position",
    staleMark = null,
    edited = false,
    firstPosition = range?.first,
    lastPosition = range?.last,
    coveredBy = coveredBy,
    updatedAt = 1_000,
  )
}
