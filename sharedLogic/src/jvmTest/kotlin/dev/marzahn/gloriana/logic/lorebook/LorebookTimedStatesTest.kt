package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.lorebook.storage.LorebookTimedStatesEntityType
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class LorebookTimedStatesTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun replacingAChatsTimedStateKeepsTheNewSetAndTombstonesTheEndedOnes() = runTest {
    LorebookLibrary(directory).use { library ->
      val chat = library.chats.started(library.chats.newChat(library.chats.character()))
      val (first, second) = library.created().entries.map { it.id }
      library.timedStates.replace(
        chat.id,
        listOf(
          LorebookTimedState(first, TimedEffect.Sticky, 1, 3, protected = false),
          LorebookTimedState(second, TimedEffect.Cooldown, 1, 4, protected = true),
        ),
      )
      val next = listOf(
        LorebookTimedState(first, TimedEffect.Sticky, 1, 5, protected = false),
        LorebookTimedState(first, TimedEffect.Cooldown, 5, 7, protected = false),
      )

      library.timedStates.replace(chat.id, next)

      assertEquals(next.toSet(), library.timedStates.of(chat.id).toSet())
      assertEquals(1, library.tombstoneKeys(LorebookTimedStatesEntityType).size)
    }
  }

  @Test
  fun replacingTheTimedStateOfAChatThatIsGoneStoresNothing() = runTest {
    LorebookLibrary(directory).use { library ->
      val entry = library.created().entries.first().id
      val missing = Uuid.random()

      val replaced = library.timedStates.replace(
        missing,
        listOf(LorebookTimedState(entry, TimedEffect.Sticky, 1, 3, protected = false)),
      )

      assertEquals(TimedStateReplaceResult.ChatGone, replaced)
      assertEquals(emptyList(), library.timedStates.of(missing))
    }
  }

  @Test
  fun timedStateOfAnEntryNoLongerStoredIsNotKept() = runTest {
    LorebookLibrary(directory).use { library ->
      val chat = library.chats.started(library.chats.newChat(library.chats.character()))
      val entry = library.created().entries.first().id
      val kept = LorebookTimedState(entry, TimedEffect.Sticky, 1, 3, protected = false)

      library.timedStates.replace(chat.id, listOf(kept, kept.copy(entryId = Uuid.random())))

      assertEquals(listOf(kept), library.timedStates.of(chat.id))
    }
  }
}
