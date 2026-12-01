package dev.marzahn.gloriana.logic.lorebook

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
  fun thePickedLorebookWinsOverTheBroughtOneUntilItIsDetached() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val brought = library.created(lorebook(name = "Brought"))
      val picked = library.created(lorebook(name = "Picked"))
      library.cards.attachBroughtByFile(brought.id, ada.id)
      library.repository.attach(picked.id, AttachTarget.Character(ada.id))

      assertEquals(AttachResult.Attached, library.cards.pick(picked.id, ada.id))
      assertEquals(picked.id, library.cards.embeddedIn(ada.id).first())
      library.repository.detach(picked.id, AttachTarget.Character(ada.id))

      assertEquals(brought.id, library.cards.embeddedIn(ada.id).first())
    }
  }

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
