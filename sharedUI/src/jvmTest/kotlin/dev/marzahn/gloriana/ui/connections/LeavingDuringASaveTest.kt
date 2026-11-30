package dev.marzahn.gloriana.ui.connections

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionWritePoint
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import dev.marzahn.gloriana.ui.state.update
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.NoKeychain
import kotlinx.coroutines.CoroutineScope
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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val PAGE_KEY = "page"
private const val PASSPHRASE = "correct horse"
private const val STORAGE_FULL = "database or disk is full"

@OptIn(ExperimentalCoroutinesApi::class)
class LeavingDuringASaveTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private fun <V : ViewModel> V.keptIn(store: ViewModelStore): V = also { store.put(PAGE_KEY, it) }

  private suspend fun CoroutineScope.connectionPage(
    library: LiveLibrary,
    store: ViewModelStore,
    route: ConnectionRoute,
  ) =
    library.koin.get<ConnectionViewModel>().keptIn(store).let { page ->
      launch(Dispatchers.Main) { page.state.collect {} }
      page.show(route)
      withTimeout(WAIT_MILLIS) { page.state.first { it is ConnectionPageState.Shown } }
      page
    }

  private suspend fun CoroutineScope.connectionPage(library: LiveLibrary, store: ViewModelStore, id: Uuid) =
    connectionPage(library, store, ConnectionRoute.Saved(id))

  private suspend fun CoroutineScope.modelSettingsPage(library: LiveLibrary, store: ViewModelStore) =
    library.koin.get<ModelSettingsViewModel>().keptIn(store).let { page ->
      launch(Dispatchers.Main) { page.state.collect {} }
      withTimeout(WAIT_MILLIS) { page.state.first { it is ModelSettingsState.Shown } }
      page
    }

  private suspend fun ConnectionViewModel.noted(): ConnectionPageState.Shown = withTimeout(WAIT_MILLIS) {
    state.first { (it as? ConnectionPageState.Shown)?.note != null }
  }.let { assertIs<ConnectionPageState.Shown>(it) }

  private suspend fun LiveLibrary.awaitRowActionsFree(id: Uuid) = withTimeout(WAIT_MILLIS) {
    koin.get<ConnectionSessions>().canActOnStored(id).first { it }
  }

  private suspend fun LiveLibrary.awaitModelSettingsSaveDone() = withTimeout(WAIT_MILLIS) {
    koin.get<ModelSettingsSessions>().isSaving.first { !it }
  }

  private suspend fun CoroutineScope.whileAnotherSaveHoldsTheWrites(library: LiveLibrary, during: suspend () -> Unit) {
    library.writes.hold()
    val other = launch(Dispatchers.IO) { library.created("Other") }
    library.writes.awaitCaught()
    during()
    library.writes.release()
    other.join()
  }

  private fun newRoute() = ConnectionRoute.New(NewConnectionStart.FromNothing, Opening.fresh(UuidV7IdFactory))

  private fun ConnectionViewModel.typeANewConnection(name: String) {
    on(
      PageIntent.Edit(FormField.Name) {
        it.copy(
          name = name,
          format = ApiFormat.OpenAiChatCompletions,
          baseUrl = "https://api.example.com/v1",
          model = "model-1",
        )
      },
    )
  }

  @Test
  fun aConnectionSaveThatFailsAfterLeavingComesBackWithWhatWasTypedAndFreesTheRow() = LiveLibrary.use { library ->
    runBlocking {
      val saved = library.created("Work")
      val left = ViewModelStore()
      val page = connectionPage(library, left, saved.id)
      page.on(PageIntent.Edit(FormField.Name) { it.copy(name = "Home") })
      library.storageFullAt = ConnectionWritePoint.UpdateRowWritten
      library.writes.hold()
      page.on(PageIntent.Save)
      library.writes.awaitCaught()

      left.clear()
      library.writes.release()
      library.awaitRowActionsFree(saved.id)
      library.storageFullAt = null

      val shown = connectionPage(library, ViewModelStore(), saved.id).noted()
      assertEquals("Home", shown.form.name)
      assertEquals(PageNote.NotSaved(SaveFailure.Storage), shown.note)
      assertEquals("Work", library.connections().single().fields.name)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aSaveThatNeedsAPassphraseAfterLeavingComesBackWithANoteSayingSo() = LiveLibrary.use(NoKeychain) { library ->
    runBlocking {
      val saved = library.created("Work")
      val left = ViewModelStore()
      val page = connectionPage(library, left, saved.id)
      page.on(PageIntent.Edit(FormField.Key) { it.copy(key = KeyEdit.typing(SecretText("sk-made-up"))) })

      whileAnotherSaveHoldsTheWrites(library) {
        page.on(PageIntent.Save)
        left.clear()
      }
      library.awaitRowActionsFree(saved.id)

      val shown = connectionPage(library, ViewModelStore(), saved.id).noted()
      assertEquals(PageNote.KeysNeededSave(KeysNeed.Passphrase), shown.note)
      assertEquals(PageActivity.Idle, shown.activity)
      assertEquals(true, shown.unsaved.hasChanges)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aSaveBlockedByLockedKeysAfterLeavingComesBackWithANoteSayingSo() = LiveLibrary.use(NoKeychain) { library ->
    runBlocking {
      library.protectWithPassphrase(PASSPHRASE)
      val saved = library.created("Work")
      library.restart()
      library.needKeys()
      val left = ViewModelStore()
      val page = connectionPage(library, left, saved.id)
      page.on(PageIntent.Edit(FormField.Key) { it.copy(key = KeyEdit.typing(SecretText("sk-made-up"))) })

      whileAnotherSaveHoldsTheWrites(library) {
        page.on(PageIntent.Save)
        left.clear()
      }
      library.awaitRowActionsFree(saved.id)

      val shown = connectionPage(library, ViewModelStore(), saved.id).noted()
      assertEquals(PageNote.KeysNeededSave(KeysNeed.Unlock), shown.note)
      assertEquals(PageActivity.Idle, shown.activity)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aPageThatTakesOverASaveBlockedOnADamagedKeysetCountsWhatTheResetWouldErase() =
    LiveLibrary.use(NoKeychain) { library ->
      runBlocking {
        library.protectWithPassphrase(PASSPHRASE)
        val saved = library.created("Work")
        library.damagePassphraseKeyset()
        library.restart()
        library.needKeys()
        val route = ConnectionRoute.Saved(saved.id)
        val sessions = library.koin.get<ConnectionSessions>()
        val left = sessions.pageOpened(route)
        val leftPage = sessions.page(route, left)
        leftPage.update { it.copy(page = PageSession(unsaved = unsavedForm(ConnectionForm.of(saved)))) }
        val saves = UnsavedSaves(leftPage, { it.page.unsaved }) { current, unsaved ->
          current.copy(page = current.page.copy(unsaved = unsaved))
        }
        assertNotNull(saves.start(ready = { _, _ -> true }))
        sessions.pageClosed(route, left)

        val reopened = connectionPage(library, ViewModelStore(), saved.id)
        val damaged = PageActivity.Unlocking(UnlockPrompt.CountingDamaged, AfterUnlock.Save)
        saves.notSaved { it.copy(page = it.page.copy(activity = damaged)) }

        withTimeout(WAIT_MILLIS) {
          reopened.state.first {
            ((it as? ConnectionPageState.Shown)?.activity as? PageActivity.Unlocking)?.prompt is
              UnlockPrompt.CountedDamaged
          }
        }
        coroutineContext.cancelChildren()
      }
    }

  @Test
  fun aNewConnectionDiscardedAndLeftDuringAFailingFirstSaveComesBackOnTheNextNewPage() = LiveLibrary.use { library ->
    runBlocking {
      val left = ViewModelStore()
      val page = connectionPage(library, left, newRoute())
      page.typeANewConnection("Home")
      library.storageFullAt = ConnectionWritePoint.InsertRowWritten
      library.writes.hold()
      page.on(PageIntent.Save)
      library.writes.awaitCaught()

      page.on(PageIntent.Discard)
      left.clear()
      library.writes.release()
      withTimeout(WAIT_MILLIS) { library.koin.get<ConnectionSessions>().isSavingANewConnection.first { !it } }
      library.storageFullAt = null

      val shown = connectionPage(library, ViewModelStore(), newRoute()).noted()
      assertEquals("Home", shown.form.name)
      assertEquals(PageNote.NotSaved(SaveFailure.Storage), shown.note)
      assertEquals(emptyList(), library.connections())
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aNewConnectionDiscardedAndLeftDuringASucceedingFirstSaveIsSavedAndLeavesNothingBehind() =
    LiveLibrary.use { library ->
      runBlocking {
        val left = ViewModelStore()
        val page = connectionPage(library, left, newRoute())
        page.typeANewConnection("Home")
        library.writes.hold()
        page.on(PageIntent.Save)
        library.writes.awaitCaught()

        page.on(PageIntent.Discard)
        left.clear()
        library.writes.release()
        withTimeout(WAIT_MILLIS) { library.koin.get<ConnectionSessions>().isSavingANewConnection.first { !it } }

        assertEquals("Home", library.connections().single().fields.name)
        val nextPage = connectionPage(library, ViewModelStore(), newRoute())
        val next = assertIs<ConnectionPageState.Shown>(nextPage.state.value)
        assertEquals("", next.form.name)
        assertNull(next.note)
        coroutineContext.cancelChildren()
      }
    }

  @Test
  fun aModelSettingsSaveThatFailsAfterLeavingComesBackWithWhatWasTyped() = LiveLibrary.use { library ->
    runBlocking {
      val left = ViewModelStore()
      val page = modelSettingsPage(library, left)
      page.edit(Sampler.Temperature, "0.7")
      library.refuseChangesTo("library_settings")
      library.writes.hold()
      page.save()
      library.writes.awaitCaught()

      left.clear()
      library.writes.release()
      library.awaitModelSettingsSaveDone()

      val shown = assertIs<ModelSettingsState.Shown>(modelSettingsPage(library, ViewModelStore()).state.value)
      assertEquals("0.7", shown.unsaved.draft[Sampler.Temperature])
      assertEquals(SaveFailure.Other, shown.note)
      assertNull(library.globalSamplers().temperature)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aModelSettingsSaveThatRunsOutOfStorageAfterLeavingSaysSoOnReopening() = LiveLibrary.use { library ->
    runBlocking {
      val left = ViewModelStore()
      val page = modelSettingsPage(library, left)
      page.edit(Sampler.Temperature, "0.7")
      library.refuseChangesTo("library_settings", because = STORAGE_FULL)
      library.writes.hold()
      page.save()
      library.writes.awaitCaught()

      left.clear()
      library.writes.release()
      library.awaitModelSettingsSaveDone()

      val shown = assertIs<ModelSettingsState.Shown>(modelSettingsPage(library, ViewModelStore()).state.value)
      assertEquals("0.7", shown.unsaved.draft[Sampler.Temperature])
      assertEquals(SaveFailure.Storage, shown.note)
      coroutineContext.cancelChildren()
    }
  }
}
