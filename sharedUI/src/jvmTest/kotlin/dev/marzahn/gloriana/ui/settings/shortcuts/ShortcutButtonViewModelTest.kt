package dev.marzahn.gloriana.ui.settings.shortcuts

import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButtons
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.testing.TestViewModels
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
private class ViewModelFixture(directory: Path) : AutoCloseable {
  private val database = guardedGlorianaDatabase(directory)
  private val scope = ApplicationScope(UnconfinedTestDispatcher()) { throw it }
  val buttons = ShortcutButtons(LibrarySettings(database, UpdatedAtClock()))
  val sessions = ShortcutSessions()
  val commands = ShortcutCommands(buttons, sessions, scope, AppMessages())
  private val viewModels = TestViewModels()
  val viewModel = viewModels.keep(ShortcutButtonViewModel(buttons, sessions, commands))

  init {
    scope.launch { viewModel.state.collect {} }
  }

  suspend fun openNew(): ShortcutButtonRoute.New {
    val route = ShortcutButtonRoute.New(Opening.fresh(UuidV7IdFactory))
    viewModel.show(route)
    viewModel.state.first { it is ShortcutPageState.Shown }
    return route
  }

  suspend fun openSaved(fields: ShortcutFields): ShortcutButtonRoute.Saved {
    val id = UuidV7IdFactory.newId()
    buttons.create(id, fields)
    val route = ShortcutButtonRoute.Saved(id)
    viewModel.show(route)
    viewModel.state.first { it is ShortcutPageState.Shown }
    return route
  }

  fun shown(): ShortcutPageState.Shown = assertIs(viewModel.state.value)

  suspend fun shownWhen(holds: (ShortcutPageState.Shown) -> Boolean): ShortcutPageState.Shown =
    withTimeout(WAIT_MILLIS) { viewModel.state.first { it is ShortcutPageState.Shown && holds(it) } }
      .let { assertIs<ShortcutPageState.Shown>(it) }

  override fun close() {
    viewModels.stop()
    scope.stopBeforeItsDatabaseCloses()
    database.close()
  }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ShortcutButtonViewModelTest {
  @TempDir
  lateinit var directory: Path

  @BeforeEach
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterEach
  fun reset() = Dispatchers.resetMain()

  @Test
  fun theViewModelsWorkHasEndedOnceItsFixtureHasClosed() = runBlocking {
    val thisThreadsEventLoop = coroutineContext.minusKey(Job)
    val work = ViewModelFixture(directory).use { fixture ->
      fixture.viewModel.viewModelScope
        .launch(thisThreadsEventLoop, CoroutineStart.UNDISPATCHED) { awaitCancellation() }
    }
    assertTrue(work.isCompleted)
  }

  @Test
  fun savingKeepsTheCaretOffset() = runBlocking {
    ViewModelFixture(directory).use { fixture ->
      val route = fixture.openNew()

      fixture.viewModel.on(ShortcutIntent.Edit(ShortcutEdit.SetLabel("OOC")))
      fixture.viewModel.on(ShortcutIntent.Edit(ShortcutEdit.SetText("(OOC: )", caretOffset = 6)))
      fixture.viewModel.on(ShortcutIntent.Save)

      val stored = fixture.buttons.button(route.opening.id).first { it != null }
      assertEquals(6, stored?.fields?.caretOffset)
    }
  }

  @Test
  fun caretAtEndOrUnsetStoresNoneAndDoesNotEnableSave() = runBlocking {
    ViewModelFixture(directory).use { fixture ->
      val route = fixture.openSaved(ShortcutFields("OOC", "(OOC: )", caretOffset = null))
      assertFalse(fixture.shown().canSave)

      fixture.viewModel.on(ShortcutIntent.Edit(ShortcutEdit.SetCaret(7)))
      assertNull(fixture.shown().fields.caretOffset)
      assertFalse(fixture.shown().canSave)
      assertFalse(fixture.sessions.current(route).losesEditsOnLeave)

      fixture.viewModel.on(ShortcutIntent.Edit(ShortcutEdit.SetCaret(6)))
      val withCaret = fixture.shownWhen { it.fields.caretOffset == 6 }
      assertTrue(withCaret.canSave)
      assertTrue(fixture.sessions.current(route).losesEditsOnLeave)

      fixture.viewModel.on(ShortcutIntent.Edit(ShortcutEdit.SetCaret(7)))
      val atEnd = fixture.shownWhen { it.fields.caretOffset == null }
      assertFalse(atEnd.canSave)
      assertFalse(fixture.sessions.current(route).losesEditsOnLeave)
    }
  }

  @Test
  fun shorteningTextClampsCaretPastTheEndToUnset() = runBlocking {
    ViewModelFixture(directory).use { fixture ->
      val route = fixture.openSaved(ShortcutFields("OOC", "(OOC: note)", caretOffset = 8))

      fixture.viewModel.on(ShortcutIntent.Edit(ShortcutEdit.SetText("short", caretOffset = 8)))
      val edited = fixture.shownWhen { it.fields.text == "short" }
      assertNull(edited.fields.caretOffset)

      fixture.viewModel.on(ShortcutIntent.Save)
      val stored = fixture.buttons.button(route.id).first { it?.fields?.text == "short" }
      assertNull(stored?.fields?.caretOffset)
    }
  }

  @Test
  fun shorteningTextKeepsCaretStillInsideTheText() = runBlocking {
    ViewModelFixture(directory).use { fixture ->
      val route = fixture.openSaved(ShortcutFields("OOC", "(OOC: note)", caretOffset = 3))

      fixture.viewModel.on(ShortcutIntent.Edit(ShortcutEdit.SetText("(OOC)", caretOffset = 3)))
      val edited = fixture.shownWhen { it.fields.text == "(OOC)" }
      assertEquals(3, edited.fields.caretOffset)

      fixture.viewModel.on(ShortcutIntent.Save)
      val stored = fixture.buttons.button(route.id).first { it?.fields?.text == "(OOC)" }
      assertEquals(3, stored?.fields?.caretOffset)
    }
  }

  @Test
  fun aCaretOnlyEditLeavesNotSavedFailureVisibleWhileATextEditClearsIt() = runBlocking {
    ViewModelFixture(directory).use { fixture ->
      val route = fixture.openSaved(ShortcutFields("OOC", "(OOC: )", caretOffset = null))
      fixture.viewModel.on(ShortcutIntent.Edit(ShortcutEdit.SetCaret(6)))
      fixture.shownWhen { it.fields.caretOffset == 6 }
      val saves = fixture.sessions.saves(route)
      saves.startUnless(ready = { _, _ -> true }, refusal = { null }, refused = { session, _ -> session })
      saves.notSaved { it.copy(notSaved = SaveFailure.Storage) }
      val failed = fixture.shownWhen { it.session.notSaved == SaveFailure.Storage }
      assertEquals(SaveFailure.Storage, failed.session.notSaved)

      fixture.viewModel.on(ShortcutIntent.Edit(ShortcutEdit.SetCaret(3)))
      val caretEdited = fixture.shownWhen { it.fields.caretOffset == 3 }
      assertEquals(SaveFailure.Storage, caretEdited.session.notSaved)

      fixture.viewModel.on(ShortcutIntent.Edit(ShortcutEdit.SetText("(OOC: !)", caretOffset = 6)))
      val textEdited = fixture.shownWhen { it.fields.text == "(OOC: !)" }
      assertNull(textEdited.session.notSaved)
    }
  }
}
