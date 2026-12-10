package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.testing.LiveLibrary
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

    fun named(name: String) = sessions.edit(route, null, PersonaIntent.SetName(name))

    fun awaitSession(route: PersonaRoute, reached: (PersonaSession) -> Boolean) = runBlocking {
      withTimeout(WAIT_MILLIS) { sessions.session(route).first(reached) }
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

    assertNull(commands.save(route))
    assertTrue(sessions.current(route).isSaving)
    assertNull(commands.save(route))
    library.writes.release()

    awaitSavedMessage()
    assertEquals(1, library.personas().count { it.fields.name == "Wren" })
  }

  @Test
  fun aNewPersonaIsStoredUnderItsOpeningsIdSoItsAvatarKeepsItsColour() = withNewPersona {
    named("Wren")
    commands.save(route)

    awaitSavedMessage()
    assertEquals(route.opening.id, library.personas().single { it.fields.name == "Wren" }.id)
    assertEquals(route.avatarId, PersonaRoute.Saved(route.opening.id).avatarId)
  }

  @Test
  fun aNewPersonaLeftWhileSavingOffersNoDiscardAndIsStillSaved() = withNewPersona {
    named("Wren")
    library.writes.hold()
    commands.save(route)

    assertFalse(sessions.current(route).losesEditsOnLeave)
    sessions.closed(route)
    library.writes.release()
    awaitSavedMessage()

    val left = sessions.current(route)
    assertTrue(left.holdsNothing)
    assertFalse(left.saved)
    assertTrue(library.personas().any { it.fields.name == "Wren" })
  }

  @Test
  fun aPersonaWithUnsavedChangesCanStillBeAskedAboutDeleting() = withNewPersona {
    val wren = library.createdPersona("Wren")
    val saved = PersonaRoute.Saved(wren.id)
    sessions.edit(saved, wren.copy, PersonaIntent.SetName("Wren Ash"))

    commands.onStored.deletes.askToDelete(wren.id)

    awaitSession(saved) { it.work.activity is ItemActivity.ConfirmingDelete }
  }

  @Test
  fun aPersonaBeingSavedIsNeitherMadeTheDefaultNorAskedAboutDeleting() = withNewPersona {
    val wren = library.createdPersona("Wren")
    val saved = PersonaRoute.Saved(wren.id)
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
    val saved = PersonaRoute.Saved(wren.id)

    assertNull(sessions.current(saved).unsaved)
    sessions.edit(saved, wren.copy, PersonaIntent.SetNote("Met at the harbour"))

    val draft = sessions.current(saved).unsaved?.draft
    assertEquals(wren.copy.copy(fields = wren.fields.copy(personaNote = "Met at the harbour")), draft)
    assertTrue(sessions.current(saved).canSave(saved))
  }

  @Test
  fun aBlankNameIsRefusedAndMarkedMissing() = withNewPersona {
    named("   ")

    assertEquals(PersonaSaveRefusal.NoName, commands.save(route))
    assertTrue(sessions.current(route).nameMissing)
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

      commands.pickAvatar(route, null, slow)
      runBlocking { withTimeout(WAIT_MILLIS) { opened.await() } }
      sessions.closed(route)
      release.complete(Unit)
      runBlocking {
        withTimeout(WAIT_MILLIS) { finished.await() }
        kotlinx.coroutines.delay(200)
      }

      assertTrue(sessions.current(route).holdsNothing)
      assertNull(sessions.current(route).unsaved?.draft?.fields?.avatar)
    }
  }

  @Test
  fun aLateAvatarPickAfterDiscardingASavedPageDoesNotApplyItsAvatar() = withNewPersona {
    TempAvatarFiles().use { files ->
      val wren = library.createdPersona("Wren")
      val saved = PersonaRoute.Saved(wren.id)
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

      commands.pickAvatar(saved, wren.copy, slow)
      runBlocking { withTimeout(WAIT_MILLIS) { opened.await() } }
      sessions.discard(saved)
      release.complete(Unit)
      runBlocking {
        withTimeout(WAIT_MILLIS) { finished.await() }
        kotlinx.coroutines.delay(200)
      }

      assertTrue(sessions.current(saved).holdsNothing)
      assertNull(sessions.current(saved).unsaved)
    }
  }
}
