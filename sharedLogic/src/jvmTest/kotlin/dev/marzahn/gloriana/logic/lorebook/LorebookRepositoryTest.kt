package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentsEntityType
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookEntriesEntityType
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookTimedStatesEntityType
import dev.marzahn.gloriana.logic.lorebook.storage.LorebooksEntityType
import dev.marzahn.gloriana.logic.storage.RowKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class LorebookRepositoryTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aLorebookWithItsEntriesAndAttachmentsReadsBackAsWritten() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val chat = library.chats.started(library.chats.newChat(ada))
      val harbor = library.created()

      val targets =
        listOf(AttachTarget.Character(ada.id), AttachTarget.Chat(chat.id), AttachTarget.Persona(chat.personaId))
      targets.forEach { assertEquals(AttachResult.Attached, library.repository.attach(harbor.id, it)) }

      assertEquals(harbor, library.stored(harbor.id))
      assertEquals(
        listOf(LorebookItem(harbor.id, harbor.name, global = false, entryCount = 2)),
        library.repository.lorebooks().first(),
      )
      targets.forEach { assertEquals(listOf(harbor.id), library.attachedIds(it)) }
      assertEquals(
        listOf(AppliedLorebook(harbor, LorebookScope.Chat)),
        library.repository.lorebooksForChat(chat.id),
      )
    }
  }

  @Test
  fun aChatReadsGlobalLorebooksAndThoseAttachedToItsCharactersButNotOthers() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val bo = library.chats.character(name = "Bo")
      val chat = library.chats.started(library.chats.newChat(ada))
      val global = library.created(lorebook(name = "World", global = true))
      val ofAda = library.created(lorebook(name = "Ada's past"))
      val ofBo = library.created(lorebook(name = "Bo's past"))
      library.repository.attach(ofAda.id, AttachTarget.Character(ada.id))
      library.repository.attach(ofBo.id, AttachTarget.Character(bo.id))

      assertEquals(
        setOf(AppliedLorebook(ofAda, LorebookScope.Character), AppliedLorebook(global, LorebookScope.Global)),
        library.repository.lorebooksForChat(chat.id).toSet(),
      )
    }
  }

  @Test
  fun eachLorebookComesOnceWithItsScopeGlobalFirstThenChatPersonaAndCharacter() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val chat = library.chats.started(library.chats.newChat(ada))
      val world = library.created(lorebook(name = "World", global = true))
      val past = library.created(lorebook(name = "Past"))
      val sailor = library.created(lorebook(name = "Sailor"))
      val night = library.created(lorebook(name = "Night"))
      library.repository.attach(past.id, AttachTarget.Character(ada.id))
      library.repository.attach(world.id, AttachTarget.Chat(chat.id))
      library.repository.attach(sailor.id, AttachTarget.Persona(chat.personaId))
      library.repository.attach(sailor.id, AttachTarget.Character(ada.id))
      library.repository.attach(night.id, AttachTarget.Chat(chat.id))

      assertEquals(
        setOf(
          AppliedLorebook(night, LorebookScope.Chat),
          AppliedLorebook(sailor, LorebookScope.Persona),
          AppliedLorebook(past, LorebookScope.Character),
          AppliedLorebook(world, LorebookScope.Global),
        ),
        library.repository.lorebooksForChat(chat.id).toSet(),
      )
    }
  }

  @Test
  fun lorebooksOfOneScopeComeInTheOrderTheyWereAttachedAndGlobalOnesByName() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val chat = library.chats.started(library.chats.newChat(ada))
      val zedWorld = library.created(lorebook(name = "Zed world", global = true))
      val abeWorld = library.created(lorebook(name = "Abe world", global = true))
      val mid = library.created(lorebook(name = "Mid"))
      val zed = library.created(lorebook(name = "Zed"))
      val abe = library.created(lorebook(name = "Abe"))
      listOf(mid, zed, abe).forEach { library.repository.attach(it.id, AttachTarget.Character(ada.id)) }

      assertEquals(
        listOf(
          AppliedLorebook(mid, LorebookScope.Character),
          AppliedLorebook(zed, LorebookScope.Character),
          AppliedLorebook(abe, LorebookScope.Character),
          AppliedLorebook(abeWorld, LorebookScope.Global),
          AppliedLorebook(zedWorld, LorebookScope.Global),
        ),
        library.repository.lorebooksForChat(chat.id),
      )
    }
  }

  @Test
  fun attachingToAMissingTargetOrLorebookIsGone() = runTest {
    LorebookLibrary(directory).use { library ->
      val harbor = library.created()
      val ada = library.chats.character()

      assertEquals(AttachResult.Gone, library.repository.attach(harbor.id, AttachTarget.Chat(Uuid.random())))
      assertEquals(AttachResult.Gone, library.repository.attach(Uuid.random(), AttachTarget.Character(ada.id)))
      assertEquals(emptyList(), library.repository.attachedTo(AttachTarget.Character(ada.id)).first())
    }
  }

  @Test
  fun detachingRemovesTheRowAndLeavesATombstone() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val harbor = library.created()
      library.repository.attach(harbor.id, AttachTarget.Character(ada.id))

      assertEquals(DetachResult.Detached, library.repository.detach(harbor.id, AttachTarget.Character(ada.id)))

      assertEquals(emptyList(), library.repository.attachedTo(AttachTarget.Character(ada.id)).first())
      assertEquals(listOf(RowKey.JoinRow(harbor.id, ada.id)), library.tombstoneKeys(LorebookAttachmentsEntityType))
    }
  }

  @Test
  fun savingWithoutAnEntryRemovesItAndItsTimedStateWithTombstones() = runTest {
    LorebookLibrary(directory).use { library ->
      val chat = library.chats.started(library.chats.newChat(library.chats.character()))
      val harbor = library.created()
      val (kept, dropped) = harbor.entries
      library.timedStates.replace(chat.id, listOf(LorebookTimedState(dropped.id, TimedEffect.Sticky, 1, 3, false)))
      val edited = harbor.copy(
        name = "Harbor city",
        entries = listOf(kept.copy(fields = kept.fields.copy(content = "Gulls cry."))),
      )

      assertEquals(LorebookSaveResult.Saved(harbor.id), library.repository.save(edited))

      assertEquals(edited, library.stored(harbor.id))
      assertEquals(emptyList(), library.timedStates.of(chat.id))
      assertEquals(listOf(RowKey.Row(dropped.id)), library.tombstoneKeys(LorebookEntriesEntityType))
      assertEquals(1, library.tombstoneKeys(LorebookTimedStatesEntityType).size)
    }
  }

  @Test
  fun aFailedSaveKeepsTheRowEntriesAndTimedStateWithoutTombstones() = runTest {
    LorebookLibrary(directory).use { library ->
      val chat = library.chats.started(library.chats.newChat(library.chats.character()))
      val harbor = library.created()
      val (kept, dropped) = harbor.entries
      val state = LorebookTimedState(dropped.id, TimedEffect.Sticky, 1, 3, false)
      library.timedStates.replace(chat.id, listOf(state))
      library.chats.faults.failing = LorebookWritePoint.EntriesRemoved

      assertEquals(
        LorebookSaveResult.Failed,
        library.repository.save(harbor.copy(name = "Harbor city", entries = listOf(kept))),
      )

      assertEquals(harbor, library.stored(harbor.id))
      assertEquals(listOf(state), library.timedStates.of(chat.id))
      assertTrue(library.database.tombstoneDao().all().isEmpty())
    }
  }

  @Test
  fun aFailedCreateStoresNothing() = runTest {
    LorebookLibrary(directory).use { library ->
      val harbor = lorebook()
      library.chats.faults.failing = LorebookWritePoint.RowWritten

      assertEquals(LorebookSaveResult.Failed, library.repository.create(harbor, folderId = null))

      assertNull(library.stored(harbor.id))
      assertEquals(emptyList(), library.repository.lorebooks().first())
      assertTrue(library.database.tombstoneDao().all().isEmpty())
    }
  }

  @Test
  fun anEntryOfAnotherLorebookIsRefusedAndStaysWhereItIs() = runTest {
    LorebookLibrary(directory).use { library ->
      val harbor = library.created()
      val town = library.created(lorebook(name = "Town"))
      val taken = harbor.entries.first()
      val stolen = town.copy(entries = town.entries + taken)

      val saved = library.repository.save(stolen)
      val created = library.repository.create(lorebook(name = "Copy").copy(entries = listOf(taken)), folderId = null)

      val refused = LorebookSaveResult.EntriesOfAnotherLorebook(setOf(taken.id))
      assertEquals(refused to refused, saved to created)
      assertEquals(harbor, library.stored(harbor.id))
      assertEquals(town, library.stored(town.id))
    }
  }

  @Test
  fun savingAMissingLorebookIsGone() = runTest {
    LorebookLibrary(directory).use { library ->
      assertEquals(LorebookSaveResult.Gone, library.repository.save(lorebook()))
    }
  }

  @Test
  fun deletingALorebookRemovesEveryRowOfItWithTombstones() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val chat = library.chats.started(library.chats.newChat(ada))
      val harbor = library.created()
      library.repository.attach(harbor.id, AttachTarget.Character(ada.id))
      library.timedStates.replace(
        chat.id,
        listOf(LorebookTimedState(harbor.entries.first().id, TimedEffect.Cooldown, 2, 5, true)),
      )

      assertEquals(LorebookDeleteResult.Deleted, library.repository.delete(harbor.id))

      assertNull(library.stored(harbor.id))
      assertEquals(emptyList(), library.repository.attachedTo(AttachTarget.Character(ada.id)).first())
      assertEquals(emptyList(), library.timedStates.of(chat.id))
      assertEquals(listOf(RowKey.Row(harbor.id)), library.tombstoneKeys(LorebooksEntityType))
      assertEquals(
        harbor.entries.map { RowKey.Row(it.id) }.toSet(),
        library.tombstoneKeys(LorebookEntriesEntityType).toSet(),
      )
      assertEquals(listOf(RowKey.JoinRow(harbor.id, ada.id)), library.tombstoneKeys(LorebookAttachmentsEntityType))
      assertEquals(1, library.tombstoneKeys(LorebookTimedStatesEntityType).size)
      assertEquals(LorebookDeleteResult.Gone, library.repository.delete(harbor.id))
    }
  }

  @Test
  fun aFailedDeleteKeepsTheWholeLorebook() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val chat = library.chats.started(library.chats.newChat(ada))
      val harbor = library.created()
      val state = LorebookTimedState(harbor.entries.first().id, TimedEffect.Cooldown, 2, 5, true)
      library.repository.attach(harbor.id, AttachTarget.Character(ada.id))
      library.timedStates.replace(chat.id, listOf(state))
      library.chats.faults.failing = LorebookWritePoint.DeleteChildrenRemoved

      assertEquals(LorebookDeleteResult.Failed, library.repository.delete(harbor.id))

      assertEquals(harbor, library.stored(harbor.id))
      assertEquals(listOf(state), library.timedStates.of(chat.id))
      assertEquals(listOf(harbor.id), library.attachedIds(AttachTarget.Character(ada.id)))
      assertTrue(library.database.tombstoneDao().all().isEmpty())
    }
  }
}
