package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.characters.Character
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class CardLorebookTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aCharacterWithNoLorebookBroughtOrPickedEmbedsNone() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val harbor = library.created()
      library.repository.attach(harbor.id, AttachTarget.Character(ada.id))

      assertNull(library.cards.embeddedIn(ada.id).first())
    }
  }

  @Test
  fun theCardEmbedsTheNewestLorebookTheFileBroughtAndKeepsTheOlderAttached() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val first = library.created(lorebook(name = "First"))
      val updated = library.created(lorebook(name = "Updated"))

      assertEquals(AttachResult.Attached, library.cards.attachBroughtByFile(first.id, ada.id))
      assertEquals(first.id, library.cards.embeddedIn(ada.id).first())
      library.cards.attachBroughtByFile(updated.id, ada.id)

      assertEquals(updated.id, library.cards.embeddedIn(ada.id).first())
      assertEquals(
        setOf(first.id, updated.id),
        library.repository.attachedTo(AttachTarget.Character(ada.id)).first().map { it.id }.toSet(),
      )
    }
  }

  @Test
  fun thePickedLorebookWinsOverTheBroughtOne() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val brought = library.created(lorebook(name = "Brought"))
      val picked = library.created(lorebook(name = "Picked"))
      library.cards.attachBroughtByFile(brought.id, ada.id)
      library.repository.attach(picked.id, AttachTarget.Character(ada.id))

      assertEquals(AttachResult.Attached, library.cards.pick(picked.id, ada.id))

      assertEquals(picked.id, library.cards.embeddedIn(ada.id).first())
      assertEquals(CardPickChange.Picked(picked.id), library.cardPick(ada.id))
    }
  }

  @Test
  fun detachingThePickedLorebookLeavesTheCardWithNoneThoughTheFileBroughtOne() = runTest {
    LorebookLibrary(directory).use { library ->
      val (ada, brought, picked) = library.characterWithBroughtAndPicked()

      library.repository.detach(picked.id, AttachTarget.Character(ada.id))

      assertNull(library.cards.embeddedIn(ada.id).first())
      assertEquals(CardPickChange.None, library.cardPick(ada.id))
      assertEquals(listOf(brought.id), library.attachedIds(AttachTarget.Character(ada.id)))
    }
  }

  @Test
  fun detachingTheStartingLorebookTheFileBroughtLeavesTheCardWithNone() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val brought = library.created(lorebook(name = "Brought"))
      library.cards.attachBroughtByFile(brought.id, ada.id)

      library.repository.detach(brought.id, AttachTarget.Character(ada.id))
      library.cards.attachBroughtByFile(library.created(lorebook(name = "Updated")).id, ada.id)

      assertNull(library.cards.embeddedIn(ada.id).first())
    }
  }

  @Test
  fun detachingALorebookTheCardDoesNotEmbedKeepsThePick() = runTest {
    LorebookLibrary(directory).use { library ->
      val (ada, brought, picked) = library.characterWithBroughtAndPicked()

      library.repository.detach(brought.id, AttachTarget.Character(ada.id))

      assertEquals(picked.id, library.cards.embeddedIn(ada.id).first())
    }
  }

  @Test
  fun deletingThePickedLorebookLeavesTheCardWithNone() = runTest {
    LorebookLibrary(directory).use { library ->
      val (ada, _, picked) = library.characterWithBroughtAndPicked()

      library.repository.delete(picked.id)

      assertNull(library.cards.embeddedIn(ada.id).first())
      assertEquals(CardPickChange.None, library.cardPick(ada.id))
    }
  }

  @Test
  fun deletingTheStartingLorebookTheFileBroughtLeavesOnlyItsCharactersWithNone() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val wren = library.chats.character()
      val brought = library.created(lorebook(name = "Brought"))
      val other = library.created(lorebook(name = "Other"))
      library.cards.attachBroughtByFile(brought.id, ada.id)
      library.cards.attachBroughtByFile(other.id, wren.id)

      library.repository.delete(brought.id)
      library.cards.attachBroughtByFile(library.created(lorebook(name = "Updated")).id, ada.id)

      assertNull(library.cards.embeddedIn(ada.id).first())
      assertEquals(other.id, library.cards.embeddedIn(wren.id).first())
    }
  }

  @Test
  fun pickingNoneInASaveLeavesTheCardWithoutALorebookThroughAnUpdate() = runTest {
    LorebookLibrary(directory).use { library ->
      val (ada, brought, _) = library.characterWithBroughtAndPicked()

      library.savedWithCharacter(ada.id, CharacterLorebookChanges(cardPick = CardPickChange.None))
      library.cards.attachBroughtByFile(brought.id, ada.id)

      assertNull(library.cards.embeddedIn(ada.id).first())
      assertEquals(CardPickChange.None, library.cardPick(ada.id))
    }
  }

  @Test
  fun aPickAfterNoneEmbedsItAgain() = runTest {
    LorebookLibrary(directory).use { library ->
      val (ada, brought, _) = library.characterWithBroughtAndPicked()
      library.savedWithCharacter(ada.id, CharacterLorebookChanges(cardPick = CardPickChange.None))

      library.savedWithCharacter(ada.id, CharacterLorebookChanges(cardPick = CardPickChange.Picked(brought.id)))

      assertEquals(brought.id, library.cards.embeddedIn(ada.id).first())
      assertEquals(CardPickChange.Picked(brought.id), library.cardPick(ada.id))
    }
  }

  @Test
  fun aSaveAttachesAndDetachesAndPicksTogether() = runTest {
    LorebookLibrary(directory).use { library ->
      val (ada, brought, picked) = library.characterWithBroughtAndPicked()
      val harbor = library.created(lorebook(name = "Harbor"))

      library.savedWithCharacter(
        ada.id,
        CharacterLorebookChanges(AttachChanges(setOf(harbor.id), setOf(picked.id)), CardPickChange.Picked(harbor.id)),
      )

      assertEquals(setOf(brought.id, harbor.id), library.attachedIds(AttachTarget.Character(ada.id)).toSet())
      assertEquals(harbor.id, library.cards.embeddedIn(ada.id).first())
    }
  }

  @Test
  fun aPickOfALorebookDeletedBeforeTheSaveLeavesThePickAsItWas() = runTest {
    LorebookLibrary(directory).use { library ->
      val (ada, _, picked) = library.characterWithBroughtAndPicked()
      val harbor = library.created(lorebook(name = "Harbor"))
      library.repository.delete(harbor.id)

      library.savedWithCharacter(
        ada.id,
        CharacterLorebookChanges(AttachChanges(attached = setOf(harbor.id)), CardPickChange.Picked(harbor.id)),
      )

      assertEquals(CardPickChange.Picked(picked.id), library.cardPick(ada.id))
      assertEquals(picked.id, library.cards.embeddedIn(ada.id).first())
    }
  }

  @Test
  fun detachingAndAttachingTheCardLorebookInOneSaveKeepsItOnTheCard() = runTest {
    LorebookLibrary(directory).use { library ->
      val (ada, _, picked) = library.characterWithBroughtAndPicked()
      val lorebooks = library.links.ofCharacter(ada.id).first()

      val reattached = lorebooks.detaching(picked.id).attaching(picked.id)
      library.savedWithCharacter(ada.id, reattached.changesSince(lorebooks))

      assertEquals(lorebooks, library.links.ofCharacter(ada.id).first())
    }
  }

  @Test
  fun detachingTheCardLorebookPicksNoneOnTheCard() = runTest {
    LorebookLibrary(directory).use { library ->
      val (ada, _, picked) = library.characterWithBroughtAndPicked()
      val lorebooks = library.links.ofCharacter(ada.id).first()

      library.savedWithCharacter(ada.id, lorebooks.detaching(picked.id).changesSince(lorebooks))

      assertNull(library.cards.embeddedIn(ada.id).first())
      assertEquals(CardPickChange.None, library.cardPick(ada.id))
    }
  }

  @Test
  fun aSaveThatPicksALorebookAndDetachesItLeavesNoneOnTheCard() = runTest {
    LorebookLibrary(directory).use { library ->
      val (ada, brought, _) = library.characterWithBroughtAndPicked()
      val lorebooks = library.links.ofCharacter(ada.id).first()

      val changed = lorebooks.pickingForCard(brought.id).detaching(brought.id)
      library.savedWithCharacter(ada.id, changed.changesSince(lorebooks))

      assertNull(library.cards.embeddedIn(ada.id).first())
    }
  }

  private suspend fun LorebookLibrary.characterWithBroughtAndPicked(): Triple<Character, Lorebook, Lorebook> {
    val ada = chats.character()
    val brought = created(lorebook(name = "Brought"))
    val picked = created(lorebook(name = "Picked"))
    cards.attachBroughtByFile(brought.id, ada.id)
    repository.attach(picked.id, AttachTarget.Character(ada.id))
    cards.pick(picked.id, ada.id)
    return Triple(ada, brought, picked)
  }

  private suspend fun LorebookLibrary.cardPick(characterId: Uuid): CardPick =
    links.ofCharacter(characterId).first().card.pick

  @Test
  fun aPickOutlivesALaterUpdateBringingAnotherLorebook() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val picked = library.created(lorebook(name = "Picked"))
      val updated = library.created(lorebook(name = "Updated"))
      library.repository.attach(picked.id, AttachTarget.Character(ada.id))
      library.cards.pick(picked.id, ada.id)

      library.cards.attachBroughtByFile(updated.id, ada.id)

      assertEquals(picked.id, library.cards.embeddedIn(ada.id).first())
    }
  }

  @Test
  fun anAttachmentKeepsWhenItWasAttachedThroughLaterUpdatesAndPicks() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val harbor = library.created()
      library.repository.attach(harbor.id, AttachTarget.Character(ada.id))
      library.clock.epochMillis = 2_000

      library.cards.attachBroughtByFile(harbor.id, ada.id)
      library.cards.pick(harbor.id, ada.id)

      val stored = library.database.lorebookAttachmentDao().attachment(harbor.id, ada.id)
      assertEquals(1_000L to 2_001L, stored?.attachedAt to stored?.updatedAt)
    }
  }

  @Test
  fun pickingALorebookTheCharacterDoesNotHaveIsGone() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val chat = library.chats.started(library.chats.newChat(ada))
      val harbor = library.created()
      library.repository.attach(harbor.id, AttachTarget.Chat(chat.id))

      assertEquals(AttachResult.Gone, library.cards.pick(harbor.id, ada.id))
      assertEquals(AttachResult.Gone, library.cards.attachBroughtByFile(harbor.id, chat.id))
      assertNull(library.cards.embeddedIn(ada.id).first())
    }
  }
}
