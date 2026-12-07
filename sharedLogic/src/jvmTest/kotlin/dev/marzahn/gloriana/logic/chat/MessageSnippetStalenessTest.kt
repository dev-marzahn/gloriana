package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.chat.storage.ChatSummaryMessages
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.MessageRange
import dev.marzahn.gloriana.logic.summary.RegenerationSources
import dev.marzahn.gloriana.logic.summary.StaleCause
import dev.marzahn.gloriana.logic.summary.Snippet
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SnippetSaveResult
import dev.marzahn.gloriana.logic.summary.SnippetWriteResult
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.logic.summary.windowTokenCounter
import dev.marzahn.gloriana.logic.summary.saveLayer0ForTest
import dev.marzahn.gloriana.logic.summary.savePromotionForTest
import dev.marzahn.gloriana.logic.summary.storage.SNIPPETS_TABLE
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class MessageSnippetStalenessTest {
  @TempDir
  lateinit var directory: Path

  private fun fixture(test: suspend SnippetStory.() -> Unit) = runTest {
    ChatLibrary(directory).use { library -> SnippetStory.started(library).test() }
  }

  @Test
  fun editingACoveredMessageMarksCoveringSnippetsStaleAndKeepsThemInTheSummary() = fixture {
    val tree = buildLayeredTree()

    assertEquals(MessageActionResult.Done, story.actions.editMessage(story.message(1), "Edited user message"))

    assertStaleIds(setOf(tree.l0a.id, tree.l1a.id, tree.l2.id))
    assertSummaryContains(tree.l2.id, stale = true)
    assertFalse(snippet(tree.l0b.id).stale)
    assertFalse(snippet(tree.l1b.id).stale)
    assertFalse(snippet(tree.l0e.id).stale)
  }

  @Test
  fun editingAMessageInTheVerbatimWindowLeavesSnippetsFresh() = fixture {
    buildLayeredTree()

    assertEquals(MessageActionResult.Done, story.actions.editMessage(story.message(10), "Edited verbatim"))

    assertStaleIds(emptySet())
  }

  @Test
  fun deletingACoveredMessageMarksCoveringSnippetsStaleAndKeepsThemInTheSummary() = fixture {
    val tree = buildLayeredTree()

    assertEquals(MessageActionResult.Done, story.actions.deleteMessages(story.chatId, setOf(story.message(3))))

    assertStaleIds(setOf(tree.l0b.id, tree.l1a.id, tree.l2.id))
    assertSummaryContains(tree.l2.id, stale = true)
    assertFalse(snippet(tree.l0a.id).stale)
    assertFalse(snippet(tree.l1b.id).stale)
  }

  @Test
  fun deletingAMessageInTheVerbatimWindowLeavesSnippetsFresh() = fixture {
    buildLayeredTree()

    assertEquals(MessageActionResult.Done, story.actions.deleteMessages(story.chatId, setOf(story.message(10))))

    assertStaleIds(emptySet())
  }

  @Test
  fun hidingAndUnhidingACoveredMessageMarkCoveringSnippetsStale() = fixture {
    val tree = buildLayeredTree()

    assertEquals(
      MessageActionResult.Done,
      story.actions.setHidden(story.chatId, setOf(story.message(5)), hidden = true),
    )
    assertStaleIds(setOf(tree.l0c.id, tree.l1b.id, tree.l2.id))
    assertSummaryContains(tree.l2.id, stale = true)

    assertEquals(
      MessageActionResult.Done,
      story.actions.setHidden(story.chatId, setOf(story.message(8)), hidden = true),
    )
    assertTrue(snippet(tree.l0e.id).stale)
    assertSummaryContains(tree.l0e.id, stale = true)
  }

  @Test
  fun unhidingACoveredMessageMarksItsCoveringSnippetsStaleAndNoOpHideDoesNot() = fixture {
    story.replied("R1")
    story.replied("R2")
    assertEquals(
      MessageActionResult.Done,
      story.actions.setHidden(story.chatId, setOf(story.message(1)), hidden = true),
    )
    val l0 = saveLayer0("L0", MessageRange(0, 2))
    val l1 = savePromotion(1, listOf(l0.id), "L1")

    assertEquals(
      MessageActionResult.Done,
      story.actions.setHidden(story.chatId, setOf(story.message(1)), hidden = true),
    )
    assertStaleIds(emptySet())

    assertEquals(
      MessageActionResult.Done,
      story.actions.setHidden(story.chatId, setOf(story.message(1)), hidden = false),
    )
    assertStaleIds(setOf(l0.id, l1.id))
    assertSummaryContains(l1.id, stale = true)
  }

  @Test
  fun switchingTheSwipeOfACoveredMessageMarksCoveringSnippetsStale() = fixture {
    story.replied("First reply")
    story.retried("Second reply")
    story.replied("Later reply")
    val l0 = saveLayer0("L0", MessageRange(0, 2))
    val l1 = savePromotion(1, listOf(l0.id), "L1")

    assertEquals(MessageActionResult.Done, story.actions.showSwipe(story.message(2), 1))
    assertStaleIds(emptySet())

    assertEquals(MessageActionResult.Done, story.actions.showSwipe(story.message(2), 0))
    assertStaleIds(setOf(l0.id, l1.id))
    assertSummaryContains(l1.id, stale = true)
  }

  @Test
  fun editingASnippetMarksDeeperCoveringSnippetsStaleAndKeepsThemInTheSummary() = fixture {
    val tree = buildLayeredTree()

    assertEquals(SnippetWriteResult.Saved, snippets.updateText(tree.l0a.id, "Rewritten L0 A"))

    assertEquals("Rewritten L0 A", snippet(tree.l0a.id).text)
    assertTrue(snippet(tree.l0a.id).edited)
    assertStaleIds(setOf(tree.l1a.id, tree.l2.id))
    assertSummaryContains(tree.l2.id, stale = true)
  }

  @Test
  fun recallRemovesWhollyRecalledSnippetsMarksPartlyCoveredOnesStaleAndUndoRestoresAll() = fixture {
    val tree = buildLayeredTree()
    assertEquals(SnippetWriteResult.Saved, snippets.markStale(tree.l0a.id))
    val beforeLayers = snippets.layers(story.chatId)

    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))

    val remainingIds = allSnippets().map { it.id }.toSet()
    assertEquals(setOf(tree.l0a.id, tree.l0b.id, tree.l1a.id, tree.l2.id), remainingIds)
    assertEquals(MessageRange(2, 2), snippet(tree.l0b.id).messageRange)
    assertStaleIds(setOf(tree.l0a.id, tree.l0b.id, tree.l1a.id, tree.l2.id))
    assertSummaryContains(tree.l2.id, stale = true)
    assertEquals(
      setOf(tree.l0c.id, tree.l0d.id, tree.l0e.id, tree.l1b.id),
      snippetTombstones(),
    )

    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))

    assertEquals(beforeLayers, snippets.layers(story.chatId))
    assertEquals(emptySet(), snippetTombstones())
  }

  @Test
  fun recallAtASnippetBoundaryRemovesItMarksItsParentStaleAndUndoRestoresExactStaleState() = fixture {
    val tree = buildLayeredTree()
    val beforeLayers = snippets.layers(story.chatId)

    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(4)))

    val remainingIds = allSnippets().map { it.id }.toSet()
    assertEquals(setOf(tree.l0a.id, tree.l0b.id, tree.l1a.id, tree.l2.id), remainingIds)
    assertStaleIds(setOf(tree.l2.id))
    assertFalse(snippet(tree.l0a.id).stale)
    assertFalse(snippet(tree.l0b.id).stale)
    assertFalse(snippet(tree.l1a.id).stale)
    assertEquals(setOf(tree.l0c.id, tree.l0d.id, tree.l0e.id, tree.l1b.id), snippetTombstones())

    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))

    assertEquals(beforeLayers, snippets.layers(story.chatId))
    assertEquals(emptySet(), snippetTombstones())
  }

  @Test
  fun newMessageAfterPartlyCoveredRecallEntersTheVerbatimWindow() = fixture {
    buildLayeredTree()

    assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))
    story.replied("Fresh reply after recall", question = "Fresh question")

    val window = snippets.observeVerbatimWindow(story.chatId).first()
    assertEquals(2L, window.lastCoveredPosition)
    assertEquals(listOf(3L, 4L), window.messages.map { it.position })
  }

  @Test
  fun recallFromTheFirstMessageRemovesEverySnippetAndUndoPutsAllBack() = fixture {
    val tree = buildLayeredTree()
    val beforeLayers = snippets.layers(story.chatId)

    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(0)))

    assertEquals(emptyList(), allSnippets())
    assertEquals(tree.allIds, snippetTombstones())

    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))

    assertEquals(beforeLayers, snippets.layers(story.chatId))
    assertEquals(emptySet(), snippetTombstones())
  }

  @Test
  fun recallInsideTheVerbatimWindowLeavesSnippetsUntouched() = fixture {
    buildLayeredTree()
    val beforeLayers = snippets.layers(story.chatId)

    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(10)))

    assertEquals(beforeLayers, snippets.layers(story.chatId))
    assertEquals(emptySet(), snippetTombstones())

    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))
    assertEquals(beforeLayers, snippets.layers(story.chatId))
  }

  @Test
  fun undoAfterEditingAStayedCoveredMessageKeepsThoseSnippetsStale() = fixture {
    val tree = buildLayeredTree()
    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))

    assertEquals(MessageActionResult.Done, story.actions.editMessage(story.message(2), "Edited while recall open"))
    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))

    assertEquals(tree.allIds, allSnippets().map { it.id }.toSet())
    assertEquals(MessageRange(2, 3), snippet(tree.l0b.id).messageRange)
    assertStaleIds(setOf(tree.l0b.id, tree.l1a.id, tree.l2.id))
    assertSummaryContains(tree.l2.id, stale = true)
    assertEquals(emptySet(), snippetTombstones())
  }

  @Test
  fun undoAfterEditingAnEarlierCoveredMessageKeepsItsAncestorsStaleWhileRestoringUntouchedOnes() = fixture {
    val tree = buildLayeredTree()
    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))

    assertEquals(MessageActionResult.Done, story.actions.editMessage(story.message(1), "Edited earlier message"))
    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))

    assertEquals(tree.allIds, allSnippets().map { it.id }.toSet())
    assertEquals(MessageRange(2, 3), snippet(tree.l0b.id).messageRange)
    assertStaleIds(setOf(tree.l0a.id, tree.l1a.id, tree.l2.id))
    assertFalse(snippet(tree.l0b.id).stale)
  }

  @Test
  fun undoAfterTheChatMovedOnLeavesSnippetsAsRecallLeftThem() = fixture {
    val tree = buildLayeredTree()
    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(4)))
    story.replied("Moved on")
    val afterRecall = snippets.layers(story.chatId)

    assertEquals(MessageActionResult.Gone, story.actions.undoRecall(recalled.undo))

    assertEquals(afterRecall, snippets.layers(story.chatId))
    assertEquals(setOf(tree.l0c.id, tree.l0d.id, tree.l0e.id, tree.l1b.id), snippetTombstones())
  }

  @Test
  fun aMessageChangeStoresChangedAsTheCause() = fixture {
    val tree = buildLayeredTree()

    assertEquals(MessageActionResult.Done, story.actions.editMessage(story.message(1), "Edited user message"))

    assertStaleCauses(
      mapOf(tree.l0a.id to StaleCause.Changed, tree.l1a.id to StaleCause.Changed, tree.l2.id to StaleCause.Changed),
    )
  }

  @Test
  fun recallStoresRecalledOnThePartlyCoveredSnippetAndChangedOnTheSnippetsBuiltFromIt() = fixture {
    val tree = buildLayeredTree()

    assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))

    assertStaleCauses(
      mapOf(tree.l0b.id to StaleCause.Recalled, tree.l1a.id to StaleCause.Changed, tree.l2.id to StaleCause.Changed),
    )
  }

  @Test
  fun recallReplacesAnEarlierCauseAndUndoPutsItBack() = fixture {
    val tree = buildLayeredTree()
    assertEquals(SnippetWriteResult.Saved, snippets.markStale(tree.l0b.id))

    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))
    assertEquals(StaleCause.Recalled, snippet(tree.l0b.id).staleCause)

    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))
    assertStaleCauses(
      mapOf(tree.l0b.id to StaleCause.Changed, tree.l1a.id to StaleCause.Changed, tree.l2.id to StaleCause.Changed),
    )
  }

  @Test
  fun undoOfARecallOnAFreshSnippetLeavesItWithoutACause() = fixture {
    buildLayeredTree()

    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))
    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))

    assertStaleCauses(emptyMap())
  }

  @Test
  fun editingThePartlyCoveredSnippetAfterARecallLetsUndoLeaveAFreshOneWithoutACause() = fixture {
    val tree = buildLayeredTree()
    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))

    assertEquals(SnippetWriteResult.Saved, writes.updateText(tree.l0b.id, "Edited while recall open"))
    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))

    assertStaleCauses(mapOf(tree.l1a.id to StaleCause.Changed, tree.l2.id to StaleCause.Changed))
  }

  @Test
  fun editingThePartlyCoveredSnippetAfterARecallLetsUndoPutItsEarlierCauseBack() = fixture {
    val tree = buildLayeredTree()
    assertEquals(SnippetWriteResult.Saved, snippets.markStale(tree.l0b.id))
    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))

    assertEquals(SnippetWriteResult.Saved, writes.updateText(tree.l0b.id, "Edited while recall open"))
    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))

    assertEquals(StaleCause.Changed, snippet(tree.l0b.id).staleCause)
  }

  @Test
  fun aMessageChangeAfterARecallReplacesItsCauseAndUndoKeepsTheLaterOne() = fixture {
    val tree = buildLayeredTree()
    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))

    assertEquals(MessageActionResult.Done, story.actions.editMessage(story.message(2), "Edited while recall open"))
    assertEquals(StaleCause.Changed, snippet(tree.l0b.id).staleCause)

    assertEquals(MessageActionResult.Done, story.actions.undoRecall(recalled.undo))
    assertStaleCauses(
      mapOf(tree.l0b.id to StaleCause.Changed, tree.l1a.id to StaleCause.Changed, tree.l2.id to StaleCause.Changed),
    )
  }

  @Test
  fun regeneratingARecalledSnippetClearsItsCause() = fixture {
    val tree = buildLayeredTree()
    assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))
    val clamped = MessageRange(2, 2)
    val expected = ChatSummaryMessages(story.library.database.chatDao())
      .inRange(story.chatId, clamped.firstPosition, clamped.lastPosition)

    assertEquals(
      SnippetWriteResult.Saved,
      writes.saveRegenerated(tree.l0b.id, "Regenerated L0 B", RegenerationSources.Messages(clamped, expected)),
    )

    assertEquals(null, snippet(tree.l0b.id).staleCause)
    assertStaleCauses(mapOf(tree.l1a.id to StaleCause.Changed, tree.l2.id to StaleCause.Changed))
  }

  @Test
  fun aFaultInTheTransactionRollsBackSnippetChangesToo() = fixture {
    story.replied("First reply")
    story.retried("Second reply")
    story.replied("Third reply")
    val l0a = saveLayer0("L0 A", MessageRange(0, 2))
    val l0b = saveLayer0("L0 B", MessageRange(3, 4))
    val l1 = savePromotion(1, listOf(l0a.id, l0b.id), "L1")
    val beforeLayers = snippets.layers(story.chatId)

    val actionsByFault = mapOf<ChatWritePoint, suspend () -> Any>(
      ChatWritePoint.MessageEdited to { story.actions.editMessage(story.message(1), "Edited") },
      ChatWritePoint.SwipeShown to { story.actions.showSwipe(story.message(2), 0) },
      ChatWritePoint.HiddenWritten to { story.actions.setHidden(story.chatId, setOf(story.message(1)), true) },
      ChatWritePoint.MessageSwipesRemoved to { story.actions.deleteMessages(story.chatId, setOf(story.message(1))) },
    )
    actionsByFault.forEach { (point, action) ->
      story.library.faults.failing = point
      assertEquals(MessageActionResult.Failed, action(), point.key)
      assertEquals(beforeLayers, snippets.layers(story.chatId), point.key)
    }

    story.library.faults.failing = ChatWritePoint.MessageSwipesRemoved
    assertEquals(RecallResult.Failed, story.actions.recall(story.chatId, story.message(1)))
    assertEquals(beforeLayers, snippets.layers(story.chatId))
    assertEquals(emptySet(), snippetTombstones())

    story.library.faults.failing = null
    val recalled = assertIs<RecallResult.Recalled>(story.actions.recall(story.chatId, story.message(3)))
    val afterRecall = snippets.layers(story.chatId)
    val tombstonesAfterRecall = snippetTombstones()
    assertEquals(setOf(l0a.id, l1.id), allSnippets().map { it.id }.toSet())

    story.library.faults.failing = ChatWritePoint.RecalledMessagesWritten
    assertEquals(MessageActionResult.Failed, story.actions.undoRecall(recalled.undo))
    assertEquals(afterRecall, snippets.layers(story.chatId))
    assertEquals(tombstonesAfterRecall, snippetTombstones())
  }
}

private data class LayeredTree(
  val l0a: Snippet,
  val l0b: Snippet,
  val l0c: Snippet,
  val l0d: Snippet,
  val l0e: Snippet,
  val l1a: Snippet,
  val l1b: Snippet,
  val l2: Snippet,
) {
  val allIds: Set<Uuid> = setOf(l0a.id, l0b.id, l0c.id, l0d.id, l0e.id, l1a.id, l1b.id, l2.id)
}

private class SnippetStory(val story: StoryChat, val snippets: SnippetRepository, val writes: SnippetWrites) {
  suspend fun buildLayeredTree(): LayeredTree {
    repeat(5) { index -> story.replied("Reply $index", question = "Question $index") }
    val l0a = saveLayer0("L0 A", MessageRange(0, 1))
    val l0b = saveLayer0("L0 B", MessageRange(2, 3))
    val l0c = saveLayer0("L0 C", MessageRange(4, 5))
    val l0d = saveLayer0("L0 D", MessageRange(6, 7))
    val l0e = saveLayer0("L0 E", MessageRange(8, 9))
    val l1a = savePromotion(1, listOf(l0a.id, l0b.id), "L1 A")
    val l1b = savePromotion(1, listOf(l0c.id, l0d.id), "L1 B")
    val l2 = savePromotion(2, listOf(l1a.id, l1b.id), "L2")
    return LayeredTree(l0a, l0b, l0c, l0d, l0e, l1a, l1b, l2)
  }

  suspend fun saveLayer0(text: String, range: MessageRange): Snippet =
    assertIs<SnippetSaveResult.Saved>(snippets.saveLayer0ForTest(story.chatId, text, range)).snippet

  suspend fun savePromotion(layer: Int, sourceIds: List<Uuid>, text: String): Snippet =
    assertIs<SnippetSaveResult.Saved>(snippets.savePromotionForTest(story.chatId, layer, sourceIds, text)).snippet

  suspend fun allSnippets(): List<Snippet> = snippets.layers(story.chatId).flatMap { it.snippets }

  suspend fun snippet(id: Uuid): Snippet = allSnippets().single { it.id == id }

  suspend fun assertStaleIds(expected: Set<Uuid>) {
    assertEquals(expected, allSnippets().filter { it.stale }.map { it.id }.toSet())
  }

  suspend fun assertStaleCauses(expected: Map<Uuid, StaleCause>) {
    val stored = allSnippets().mapNotNull { snippet -> snippet.staleCause?.let { snippet.id to it } }.toMap()
    assertEquals(expected, stored)
  }

  suspend fun assertSummaryContains(id: Uuid, stale: Boolean) {
    val inSummary = snippets.summary(story.chatId).single { it.id == id }
    assertEquals(stale, inSummary.stale)
  }

  suspend fun snippetTombstones(): Set<Uuid> = story.library.database.tombstoneDao().all()
    .filter { it.entityType == SNIPPETS_TABLE }
    .map { assertIs<RowKey.Row>(it.rowKey).id }
    .toSet()

  companion object {
    suspend fun started(library: ChatLibrary): SnippetStory {
      val story = StoryChat.started(library)
      val clock = UpdatedAtClock(library.clock)
      val settings = SummarySettingsStore(
        library.database,
        LibrarySettings(library.database, clock),
        library.connections.lookup,
      )
      val writes = SnippetWrites(
        library.database,
        library.database.snippetDao(),
        UuidV7IdFactory,
        clock,
        ChatSummaryMessages(library.database.chatDao()),
      )
      val snippets = SnippetRepository(
        database = library.database,
        dao = library.database.snippetDao(),
        writes = writes,
        chats = library.repository,
        settings = settings,
        windowTokens = library.windowTokenCounter(),
      )
      return SnippetStory(story, snippets, writes)
    }
  }
}
