package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.awt.Color
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class PersonaViewModelTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  @Test
  fun aNewPersonaOnceSavedShowsItsStoredPageAndNeverAnEmptyUnsavedOne() = LiveLibrary.use { library ->
    runBlocking {
      val route = PersonaRoute.New(Opening.fresh(UuidV7IdFactory))
      val page = library.viewModel<PersonaViewModel>()
      val seen = CopyOnWriteArrayList<PersonaPageState>()
      launch(Dispatchers.Main) { page.state.collect { seen += it } }
      page.show(route)
      withTimeout(WAIT_MILLIS) { page.state.first { it is PersonaPageState.Shown } }
      page.on(PersonaIntent.SetName("Wren"))
      page.on(PersonaIntent.Save)

      val saved = withTimeout(WAIT_MILLIS) {
        page.state.first { it is PersonaPageState.Shown && it.stored != null }
      } as PersonaPageState.Shown

      assertEquals(PersonaRoute.Saved(route.opening.id), saved.route)
      assertEquals("Wren", saved.fields.name)
      assertTrue(
        seen.filterIsInstance<PersonaPageState.Shown>()
          .none { it.route is PersonaRoute.New && it.session.unsaved == null },
      )
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun pickingReplacingRemovingAndSavingAnAvatarUpdatesTheStoredPersona() = LiveLibrary.use { library ->
    TempAvatarFiles().use { files ->
      runBlocking {
        val firstFile = files.png("first.png", Color.RED)
        val secondFile = files.png("second.png", Color.BLUE)
        val wren = library.createdPersona("Wren")
        val assets = library.koin.get<AssetFiles>()
        val page = library.viewModel<PersonaViewModel>()
        val collector = launch(Dispatchers.Main) { page.state.collect {} }
        page.show(PersonaRoute.Saved(wren.id))
        withTimeout(WAIT_MILLIS) { page.state.first { it is PersonaPageState.Shown } }

        page.on(PersonaIntent.PickAvatar(firstFile))
        val picked = withTimeout(WAIT_MILLIS) {
          page.state.first { it is PersonaPageState.Shown && it.fields.avatar != null }
        } as PersonaPageState.Shown
        val firstHash = assertNotNull(picked.fields.avatar)
        assertEquals(assets.pathOf(firstHash), picked.avatarPath)
        assertTrue(picked.canSave)
        assertTrue(picked.losesEditsOnLeave)

        page.on(PersonaIntent.PickAvatar(secondFile))
        val replaced = withTimeout(WAIT_MILLIS) {
          page.state.first {
            it is PersonaPageState.Shown && it.fields.avatar != null && it.fields.avatar != firstHash
          }
        } as PersonaPageState.Shown
        val secondHash = assertNotNull(replaced.fields.avatar)
        assertNotEquals(firstHash, secondHash)
        assertEquals(assets.pathOf(secondHash), replaced.avatarPath)

        page.on(PersonaIntent.Save)
        withTimeout(WAIT_MILLIS) {
          page.state.first {
            it is PersonaPageState.Shown &&
              it.stored?.persona?.fields?.avatar == secondHash &&
              it.session.isIdle &&
              !it.canSave
          }
        }
        assertEquals(secondHash, library.personas().single { it.id == wren.id }.fields.avatar)

        page.on(PersonaIntent.SetAvatar(null))
        val removed = withTimeout(WAIT_MILLIS) {
          page.state.first { it is PersonaPageState.Shown && it.fields.avatar == null }
        } as PersonaPageState.Shown
        assertNull(removed.avatarPath)
        assertTrue(removed.canSave)

        page.on(PersonaIntent.Save)
        withTimeout(WAIT_MILLIS) {
          page.state.first {
            it is PersonaPageState.Shown &&
              it.stored?.persona?.fields?.avatar == null &&
              it.session.isIdle &&
              !it.canSave
          }
        }
        assertNull(library.personas().single { it.id == wren.id }.fields.avatar)
        collector.cancel()
      }
    }
  }

  @Test
  fun pickingThenRemovingOnAnEmptyNewPersonaLeavesNoUnsavedChanges() = LiveLibrary.use { library ->
    TempAvatarFiles().use { files ->
      runBlocking {
        val image = files.png("first.png", Color.GREEN)
        val route = PersonaRoute.New(Opening.fresh(UuidV7IdFactory))
        val page = library.viewModel<PersonaViewModel>()
        val collector = launch(Dispatchers.Main) { page.state.collect {} }
        page.show(route)
        val initial = withTimeout(WAIT_MILLIS) {
          page.state.first { it is PersonaPageState.Shown }
        } as PersonaPageState.Shown
        assertFalse(initial.losesEditsOnLeave)

        page.on(PersonaIntent.PickAvatar(image))
        val picked = withTimeout(WAIT_MILLIS) {
          page.state.first { it is PersonaPageState.Shown && it.fields.avatar != null }
        } as PersonaPageState.Shown
        assertTrue(picked.losesEditsOnLeave)

        page.on(PersonaIntent.SetAvatar(null))
        val removed = withTimeout(WAIT_MILLIS) {
          page.state.first { it is PersonaPageState.Shown && it.fields.avatar == null }
        } as PersonaPageState.Shown
        assertFalse(removed.losesEditsOnLeave)
        collector.cancel()
      }
    }
  }
}
