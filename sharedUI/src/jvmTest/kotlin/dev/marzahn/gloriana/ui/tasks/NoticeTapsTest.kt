package dev.marzahn.gloriana.ui.tasks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.OnceSetupEnded
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.ImportStatusListener
import dev.marzahn.gloriana.logic.characters.LorebooksOnUpdate
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.logic.tasks.KeepAliveLosses
import dev.marzahn.gloriana.logic.tasks.TaskHold
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import dev.marzahn.gloriana.ui.bulkimport.BulkImportOrigin
import dev.marzahn.gloriana.ui.bulkimport.openBulkImport
import dev.marzahn.gloriana.ui.characters.CardImporter
import dev.marzahn.gloriana.ui.characters.CharacterImports
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.chats.ChatRoute
import dev.marzahn.gloriana.ui.chats.openChat
import dev.marzahn.gloriana.ui.files.ActiveImports
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.UnsavedPage
import dev.marzahn.gloriana.ui.setup.SetupGate
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private object Unheld : KeepAlive {
  override suspend fun start(shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses) = Unit

  override fun stop() = Unit

  override fun holdWhileRunning(): TaskHold = TaskHold { }
}

private class AskingImporter : CardImporter {
  override suspend fun import(
    files: List<PickedFile>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    listener: ImportStatusListener,
    folderId: Uuid?,
  ): List<FileImportResult> {
    val wren = CharacterSummary(Uuid.random(), "Wren", null, creator = "", characterVersion = "")
    alreadyInLibrary.ask(AlreadyInLibrary("wren.png", wren, 0, LorebooksOnUpdate.NoneInvolved, false))
    awaitCancellation()
  }

  override suspend fun nameOf(id: Uuid): String? = null
}

private object Picked : PickedFile {
  override val name = "wren.png"

  override fun open(): OpenedFile = OpenedFile.Unavailable
}

@OptIn(ExperimentalCoroutinesApi::class)
class NoticeTapsTest {
  private val dispatcher = StandardTestDispatcher()
  private val scope = ApplicationScope(dispatcher) { throw it }
  private val failsOnProblem = ProblemLog { message, cause -> throw AssertionError(message, cause) }
  private val runner = TaskRunner(scope, Unheld)
  private val imports =
    CharacterImports(AskingImporter(), runner, scope, AppMessages(), failsOnProblem, ActiveImports())
  private val taps = NoticeTaps(imports) { it.openBulkImport(BulkImportOrigin.Library) }
  private val oren = Uuid.random()
  private val navigator = ShellNavigator(
    Destination.entries.associateWith { mutableListOf(it.root) },
    mutableStateOf(Destination.Settings),
    mutableStateOf(LibraryKind.Presets),
  )

  @AfterTest
  fun stop() = scope.cancel()

  private fun runTapTest(test: suspend TestScope.() -> Unit) = runTest(dispatcher) {
    backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { taps.openWhileShown(navigator) }
    test()
  }

  @Test
  fun `a reply's tap opens its chat on Chats' stack`() = runTapTest {
    taps.tapped(NoticeTap.Chat(oren))
    runCurrent()
    assertEquals(Destination.Chats, navigator.current)
    assertEquals(listOf(Destination.Chats.root, ChatRoute(oren)), navigator.stack(Destination.Chats))
  }

  @Test
  fun `a reply's tap while another chat shows puts its chat in that one's place`() = runTapTest {
    navigator.openChat(Uuid.random())
    navigator.select(Destination.Settings)
    taps.tapped(NoticeTap.Chat(oren))
    runCurrent()
    assertEquals(Destination.Chats, navigator.current)
    assertEquals(listOf(Destination.Chats.root, ChatRoute(oren)), navigator.stack(Destination.Chats))
  }

  @Test
  fun `the tap for replies in several chats opens Chats at its root`() = runTapTest {
    navigator.select(Destination.Chats)
    navigator.push(ChatRoute(oren))
    navigator.select(Destination.Settings)
    taps.tapped(NoticeTap.Chats)
    runCurrent()
    assertEquals(Destination.Chats, navigator.current)
    assertEquals(listOf(Destination.Chats.root), navigator.stack(Destination.Chats))
  }

  @Test
  fun `an import's tap opens Library on Characters`() = runTapTest {
    taps.tapped(NoticeTap.Characters)
    runCurrent()
    assertEquals(Destination.Library, navigator.current)
    assertEquals(LibraryKind.Characters, navigator.libraryKind)
  }

  @Test
  fun `the starting row's tap leaves the app as it was`() = runTapTest {
    taps.tapped(NoticeTap.App)
    runCurrent()
    assertEquals(Destination.Settings, navigator.current)
    assertEquals(LibraryKind.Presets, navigator.libraryKind)
  }

  @Test
  fun `the tap of an import waiting for an answer opens Characters and the question`() = runTapTest {
    imports.start(listOf(Picked))
    val question = imports.state.first { it.question != null }.question
    assertEquals(false, question?.showing)
    taps.tapped(NoticeTap.ImportQuestion)
    runCurrent()
    assertEquals(Destination.Library, navigator.current)
    assertEquals(LibraryKind.Characters, navigator.libraryKind)
    assertTrue(imports.state.value.question?.showing == true)
  }

  @Test
  fun `the question shows only once the user leaves an unsaved page for it`() = runTapTest {
    val editing = CharacterRoute(Uuid.random())
    navigator.push(editing, Destination.Library)
    navigator.unsaved.guard(editing) { UnsavedPage("Leave?", "Changes go.", "Wren", discard = {}) }
    imports.start(listOf(Picked))
    imports.state.first { it.question != null }
    taps.tapped(NoticeTap.ImportQuestion)
    runCurrent()
    val leave = checkNotNull(navigator.pendingLeave)
    leave.keepEditing()
    assertEquals(false, imports.state.value.question?.showing)
    taps.tapped(NoticeTap.ImportQuestion)
    runCurrent()
    checkNotNull(navigator.pendingLeave).discardAndLeave()
    assertEquals(true, imports.state.value.question?.showing)
  }

  @HeavyUi
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun `a tap made during the first setup waits until the setup ends`() = runComposeUiTest {
    var gate by mutableStateOf(SetupGate.Checking)
    setContent { OnceSetupEnded(gate) { OpenNoticeTaps(taps, navigator) } }
    taps.tapped(NoticeTap.Chat(oren))
    gate = SetupGate.Shown
    waitForIdle()
    assertEquals(Destination.Settings, navigator.current)
    gate = SetupGate.Ended
    waitUntil { navigator.current == Destination.Chats }
    assertEquals(listOf(Destination.Chats.root, ChatRoute(oren)), navigator.stack(Destination.Chats))
  }

  @Test
  fun `a tap made before the shell shows opens once it does`() = runTest(dispatcher) {
    taps.tapped(NoticeTap.Chat(oren))
    backgroundScope.launch { taps.openWhileShown(navigator) }
    runCurrent()
    assertEquals(listOf(Destination.Chats.root, ChatRoute(oren)), navigator.stack(Destination.Chats))
  }
}
