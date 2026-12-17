package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.joinChildren
import dev.marzahn.gloriana.ui.testing.withIsolatedScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

class PersonaCommandsTest {
  private class Fixture(val library: LiveLibrary) {
    val sessions: PersonaSessions = library.koin.get()
    val commands: PersonaCommands = library.koin.get()
    val route = PersonaRoute.New(Opening.fresh(UuidV7IdFactory))
    val edited = route.edited

    fun named(name: String) = sessions.edit(edited, null, PersonaIntent.SetName(name))

    fun awaitSession(edited: EditedPersona, reached: (PersonaSession) -> Boolean) = runBlocking {
      withTimeout(WAIT_MILLIS) { sessions.session(edited).first(reached) }
    }

    fun awaitSavedMessage(): String = runBlocking {
      withTimeout(WAIT_MILLIS) { library.koin.get<AppMessages>().messages.first().text }
    }
  }

  private val Persona.copy get() = PersonaCopy(fields, emptySet())

  private fun withNewPersona(block: Fixture.() -> Unit) = LiveLibrary.use { Fixture(it).block() }

  @Test
  fun aSecondSaveWhileTheFirstIsWritingCreatesNothingMore() = withNewPersona {
    named("Wren")
    library.writes.hold()

    assertNull(commands.save(edited))
    assertTrue(sessions.current(edited).isSaving)
    assertNull(commands.save(edited))
    library.writes.release()

    awaitSavedMessage()
    assertEquals(1, library.personas().count { it.fields.name == "Wren" })
  }

  @Test
  fun aNewPersonaIsStoredUnderItsOpeningsIdSoItsAvatarKeepsItsColour() = withNewPersona {
    named("Wren")
    commands.save(edited)

    awaitSavedMessage()
    assertEquals(route.opening.id, library.personas().single { it.fields.name == "Wren" }.id)
    assertEquals(route.avatarId, PersonaRoute.Saved(route.opening.id).avatarId)
  }

  @Test
  fun aNewPersonaLeftWhileSavingOffersNoDiscardAndIsStillSaved() = withNewPersona {
    named("Wren")
    library.writes.hold()
    commands.save(edited)

    assertFalse(sessions.current(edited).losesEditsOnLeave)
    sessions.closed(edited)
    library.writes.release()
    awaitSavedMessage()

    val left = sessions.current(edited)
    assertTrue(left.holdsNothing)
    assertFalse(left.saved)
    assertTrue(library.personas().any { it.fields.name == "Wren" })
  }

  @Test
  fun aPersonaWithUnsavedChangesCanStillBeAskedAboutDeleting() = withNewPersona {
    val wren = library.createdPersona("Wren")
    val saved = EditedPersona.Stored(wren.id)
    sessions.edit(saved, wren.copy, PersonaIntent.SetName("Wren Ash"))

    commands.onStored.deletes.askToDelete(wren.id)

    awaitSession(saved) { it.work.activity is ItemActivity.ConfirmingDelete }
  }

  @Test
  fun aPersonaBeingSavedIsNeitherMadeTheDefaultNorAskedAboutDeleting() = withNewPersona {
    val wren = library.createdPersona("Wren")
    val saved = EditedPersona.Stored(wren.id)
    sessions.edit(saved, wren.copy, PersonaIntent.SetName("Wren Ash"))
    library.writes.hold()
    commands.save(saved)

    commands.onStored.makeDefault(wren.id, wren.fields.name)
    commands.onStored.deletes.askToDelete(wren.id)
    library.writes.release()
    awaitSavedMessage()

    assertEquals(ItemActivity.Idle, sessions.current(saved).work.activity)
    assertTrue(library.defaultPersona().id != wren.id)
  }

  @Test
  fun aSavedPersonaOpensWithNoDraftAndItsFirstEditStartsOneFromTheStoredFields() = withNewPersona {
    val wren = library.createdPersona("Wren")
    val saved = EditedPersona.Stored(wren.id)

    assertNull(sessions.current(saved).unsaved)
    sessions.edit(saved, wren.copy, PersonaIntent.SetNote("Met at the harbour"))

    val draft = sessions.current(saved).unsaved?.draft
    assertEquals(wren.copy.copy(fields = wren.fields.copy(personaNote = "Met at the harbour")), draft)
    assertTrue(sessions.current(saved).canSave(saved))
  }

  @Test
  fun aBlankNameIsRefusedAndMarkedMissing() = withNewPersona {
    named("   ")

    assertEquals(PersonaSaveRefusal.NoName, commands.save(edited))
    assertTrue(sessions.current(edited).nameMissing)
  }

  @Test
  fun aLateAvatarPickAfterClosingANewPageDoesNotRecreateItsSession() = withNewPersona {
    TempAvatarFiles().use { files ->
      val real = files.png("late.png", Color.RED)
      val opened = CompletableDeferred<Unit>()
      val release = CompletableDeferred<Unit>()
      val finished = CompletableDeferred<Unit>()
      val slow = object : PickedFile {
        override val name = real.name

        override fun open(): OpenedFile {
          opened.complete(Unit)
          runBlocking { release.await() }
          return real.open().also { finished.complete(Unit) }
        }
      }

      withIsolatedScope { pickScope ->
        val isolatedCommands = PersonaCommands(library.koin.get(), sessions, pickScope, library.koin.get())
        isolatedCommands.pickAvatar(edited, null, slow)
        withTimeout(WAIT_MILLIS) { opened.await() }
        sessions.closed(edited)
        release.complete(Unit)
        withTimeout(WAIT_MILLIS) { finished.await() }
        pickScope.joinChildren()
      }

      assertTrue(sessions.current(edited).holdsNothing)
      assertNull(sessions.current(edited).unsaved?.draft?.fields?.avatar)
    }
  }

  @Test
  fun aLateAvatarPickAfterDiscardingASavedPageDoesNotApplyItsAvatar() = withNewPersona {
    TempAvatarFiles().use { files ->
      val wren = library.createdPersona("Wren")
      val saved = EditedPersona.Stored(wren.id)
      val real = files.png("late.png", Color.BLUE)
      val opened = CompletableDeferred<Unit>()
      val release = CompletableDeferred<Unit>()
      val finished = CompletableDeferred<Unit>()
      val slow = object : PickedFile {
        override val name = real.name

        override fun open(): OpenedFile {
          opened.complete(Unit)
          runBlocking { release.await() }
          return real.open().also { finished.complete(Unit) }
        }
      }

      withIsolatedScope { pickScope ->
        val isolatedCommands = PersonaCommands(library.koin.get(), sessions, pickScope, library.koin.get())
        isolatedCommands.pickAvatar(saved, wren.copy, slow)
        withTimeout(WAIT_MILLIS) { opened.await() }
        sessions.discard(saved)
        release.complete(Unit)
        withTimeout(WAIT_MILLIS) { finished.await() }
        pickScope.joinChildren()
      }

      assertTrue(sessions.current(saved).holdsNothing)
      assertNull(sessions.current(saved).unsaved)
    }
  }

  @Test
  fun pickingAnAvatarAppliesItToAnOpenSession() = withNewPersona {
    TempAvatarFiles().use { files ->
      val real = files.png("picked.png", Color.GREEN)
      withIsolatedScope { pickScope ->
        val isolatedCommands = PersonaCommands(library.koin.get(), sessions, pickScope, library.koin.get())
        isolatedCommands.pickAvatar(edited, null, real)
        pickScope.joinChildren()
      }

      assertTrue(sessions.current(edited).unsaved?.draft?.fields?.avatar != null)
    }
  }

  @Test
  fun aPersonaOpenedFromLibraryAndFromChatSharesOneSession() = withNewPersona {
    val wren = library.createdPersona("Wren")
    val fromLibrary = PersonaRoute.Saved(wren.id, LibraryPageFrom.Library)
    val fromChat = PersonaRoute.Saved(wren.id, LibraryPageFrom.Chat)

    assertEquals(fromLibrary.edited, fromChat.edited)
    sessions.edit(fromChat.edited, wren.copy, PersonaIntent.SetName("Wren Ash"))
    assertEquals("Wren Ash", sessions.current(fromLibrary.edited).unsaved?.draft?.fields?.name)
  }
}
