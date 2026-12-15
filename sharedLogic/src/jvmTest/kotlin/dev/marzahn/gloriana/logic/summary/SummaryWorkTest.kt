package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class SummaryWorkTest {
  private val chatId = Uuid.random()

  @Test
  fun countTriggerTakesOldestBCountedMessagesAndWrapsLeadingHiddenMessages() = runTest {
    val messages = listOf(
      message(0, hidden = true),
      message(1),
      message(2, hidden = true),
      message(3),
      message(4),
      message(5),
      message(6),
      message(7),
      message(8),
      message(9),
    )
    val settings = SummarySettings(verbatimMessages = 6, snippetMessages = 2)
    val cut = dueCut(VerbatimWindow(lastCoveredPosition = null, messages = messages), settings) { 0 }

    assertEquals(MessageRange(0, 3), cut?.range)
    assertEquals(listOf(1L, 3L), cut?.counted?.map { it.position })
    assertEquals(listOf(0L, 1L, 2L, 3L), cut?.snapshot?.map { it.position })
  }

  @Test
  fun tokenTriggerRespectsTwoMessageFloor() = runTest {
    val settings = SummarySettings(verbatimMessages = 10, snippetMessages = 2, verbatimTokens = 100)
    val atFloor = (0L..2L).map { message(it) }
    val aboveFloor = (0L..3L).map { message(it) }

    assertNull(dueCut(VerbatimWindow(null, atFloor), settings) { 500 })

    val cut = dueCut(VerbatimWindow(null, aboveFloor), settings) { 500 }
    assertEquals(MessageRange(0, 1), cut?.range)
    assertEquals(listOf(0L, 1L), cut?.counted?.map { it.position })
  }

  @Test
  fun summaryCountdownMatchesDueCutAtTokenBoundaryAndFloor() = runTest {
    val settings = SummarySettings(verbatimMessages = 30, snippetMessages = 3, verbatimTokens = 1_000)
    val belowFloor = VerbatimWindow(null, (0L..2L).map { message(it) })
    val atFloor = VerbatimWindow(null, (0L..4L).map { message(it) })

    val overLimitBelowFloor = summaryCountdown(
      belowFloor,
      settings,
      snippetCount = 0,
      TokenCount(1_200, CountKind.Exact),
    )
    assertFalse(overLimitBelowFloor.cutDue)
    assertEquals(TokenCount(0, CountKind.Exact), overLimitBelowFloor.tokensUntilCut)

    val exactlyAtLimit = summaryCountdown(atFloor, settings, snippetCount = 0, TokenCount(1_000, CountKind.Exact))
    assertFalse(exactlyAtLimit.cutDue)
    assertEquals(TokenCount(0, CountKind.Exact), exactlyAtLimit.tokensUntilCut)

    val overLimitAtFloor = summaryCountdown(atFloor, settings, snippetCount = 0, TokenCount(1_001, CountKind.Estimate))
    assertTrue(overLimitAtFloor.cutDue)
    assertEquals(TokenCount(0, CountKind.Estimate), overLimitAtFloor.tokensUntilCut)
  }

  @Test
  fun promotionPicksLowestFullLayerAndNeverPromotesDeepestLayer() {
    val settings = SummarySettings(layerSize = 3, promoted = 2, layers = 3)
    val l2Full = (0L..2L).map { snippet(layer = 2, position = it) }
    assertNull(duePromotion(l2Full, settings))

    val l0Full = (0L..2L).map { snippet(layer = 0, position = it) }
    val l1Full = (0L..2L).map { snippet(layer = 1, position = it) }
    val promotion = duePromotion(l2Full + l1Full + l0Full, settings)
    assertEquals(1, promotion?.targetLayer)
    assertEquals(l0Full.take(2).map { it.id }, promotion?.sources?.map { it.id })
  }

  @Test
  fun singleLayerSettingNeverPromotes() {
    val settings = SummarySettings(layerSize = 2, promoted = 2, layers = 1)
    val l0Full = listOf(snippet(layer = 0, position = 0), snippet(layer = 0, position = 1))
    assertNull(duePromotion(l0Full, settings))
  }

  private fun message(position: Long, hidden: Boolean = false) = ChatMessage(
    id = Uuid.random(),
    position = position,
    role = if (position % 2 == 0L) MessageRole.Character else MessageRole.User,
    speakingCharacterId = null,
    hidden = hidden,
    shown = Swipe(Uuid.random(), 0, "Message $position", "", SwipeEnd.Complete),
    swipeCount = 1,
    failedNewSwipe = null,
  )

  private fun snippet(layer: Int, position: Long) = Snippet(
    id = Uuid.random(),
    chatId = chatId,
    layer = layer,
    position = position,
    text = "S-$layer-$position",
    staleCause = null,
    edited = false,
    messageRange = if (layer == 0) MessageRange(position * 2, position * 2 + 1) else null,
    coveredBy = null,
  )
}
