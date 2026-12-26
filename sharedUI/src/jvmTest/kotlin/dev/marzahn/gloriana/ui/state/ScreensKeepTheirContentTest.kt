package dev.marzahn.gloriana.ui.state

import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatTitle
import dev.marzahn.gloriana.logic.chat.ChatTitleCheck
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.ui.chats.ChatPage
import dev.marzahn.gloriana.ui.chats.ChatUi
import dev.marzahn.gloriana.ui.chats.ChatViewModel
import dev.marzahn.gloriana.ui.chats.ChatsState
import dev.marzahn.gloriana.ui.chats.ChatsViewModel
import dev.marzahn.gloriana.ui.chats.startedChat
import dev.marzahn.gloriana.ui.library.LibraryState
import dev.marzahn.gloriana.ui.library.LibraryViewModel
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.loaded
import dev.marzahn.gloriana.ui.lorebooks.LorebookPageState
import dev.marzahn.gloriana.ui.lorebooks.LorebookRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookViewModel
import dev.marzahn.gloriana.ui.lorebooks.LorebooksViewModel
import dev.marzahn.gloriana.ui.personas.PersonasViewModel
import dev.marzahn.gloriana.ui.presets.PresetsViewModel
import dev.marzahn.gloriana.ui.regexscripts.RegexSetPageState
import dev.marzahn.gloriana.ui.regexscripts.RegexSetRoute
import dev.marzahn.gloriana.ui.regexscripts.RegexSetViewModel
import dev.marzahn.gloriana.ui.regexscripts.RegexSetsViewModel
import dev.marzahn.gloriana.ui.regexscripts.blankRegexScript
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGateDecision
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGateStatus
import dev.marzahn.gloriana.ui.settings.ConnectionsList
import dev.marzahn.gloriana.ui.settings.SettingsViewModel
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.koin.core.module.Module
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private val LongEnoughToStopReading = 6.seconds
private val LongEnoughToSettleTyping = 1.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ScreensKeepTheirContentTest {
  private val main = UnconfinedTestDispatcher()

  @BeforeTest
  fun main() = Dispatchers.setMain(main)

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private fun inLibrary(extraModule: Module = module {}, check: suspend LiveLibrary.() -> Unit) =
    LiveLibrary.use(extraModule = extraModule) { library -> runBlocking { library.check() } }

  private class AllowsScriptsThenNeverAnswersAgain : JavaScriptGate {
    private val answered = AtomicBoolean(false)

    override suspend fun evaluate(): JavaScriptGateDecision {
      if (answered.getAndSet(true)) awaitCancellation()
      return JavaScriptGateDecision(JavaScriptGateStatus.Allowed)
    }
  }

  private suspend fun <S> StateFlow<S>.keepsContentWhileAway(
    hasContent: (S) -> Boolean,
    whileAway: suspend () -> Unit,
    showsTheChange: (S) -> Boolean,
  ) {
    shownUntil(hasContent)
    main.scheduler.advanceTimeBy(LongEnoughToStopReading)
    whileAway()

    val seen = shownUntil { hasContent(it) && showsTheChange(it) }

    assertEquals(emptyList(), seen.filterNot(hasContent))
  }

  private suspend fun <S> StateFlow<S>.shownUntil(reached: (S) -> Boolean): List<S> = buildList {
    withTimeout(WAIT_MILLIS) {
      this@shownUntil
        .onEach { shown ->
          add(shown)
          main.scheduler.advanceTimeBy(LongEnoughToSettleTyping)
        }
        .first(reached)
    }
  }

  private suspend fun <T> StateFlow<Listing<T>>.listKeepsItsRows(addRow: suspend () -> Unit) {
    val rows = withTimeout(WAIT_MILLIS) { first { it.loaded != null } }.loaded.orEmpty().size
    keepsContentWhileAway({ it.loaded != null }, addRow) { it.loaded.orEmpty().size == rows + 1 }
  }

  private suspend fun LiveLibrary.rename(chatId: Uuid, title: String) {
    koin.get<ChatRepository>().rename(chatId, assertIs<ChatTitleCheck.Valid>(ChatTitle.check(title)).title)
  }

  private suspend fun LiveLibrary.savedLorebook(name: String): Uuid {
    val lorebook = Lorebook(UuidV7IdFactory.newId(), name, global = false, entries = emptyList())
    assertIs<LorebookSaveResult.Saved>(koin.get<LorebookRepository>().create(lorebook, folderId = null))
    return lorebook.id
  }

  private suspend fun LiveLibrary.save(set: RegexSet) = koin.get<RegexSetRepository>().save(set)

  private val ChatsState.titles: List<String>? get() = (this as? ChatsState.Loaded)?.rows?.map { it.title }

  @Test
  fun chats() = inLibrary {
    val chat = startedChat()
    viewModel<ChatsViewModel>().state.keepsContentWhileAway(
      hasContent = { it is ChatsState.Loaded },
      whileAway = { rename(chat, "Renamed") },
      showsTheChange = { it.titles == listOf("Renamed") },
    )
  }

  @Test
  fun searchedChats() = inLibrary {
    val chat = startedChat()
    rename(chat, "Harbour watch")
    val chats = viewModel<ChatsViewModel>()
    chats.setSearchText("Harbour")
    chats.state.keepsContentWhileAway(
      hasContent = { it is ChatsState.Loaded && it.rows.isNotEmpty() && it.activeQuery == "Harbour" && !it.searching },
      whileAway = { rename(chat, "Harbour lights") },
      showsTheChange = { it.titles == listOf("Harbour lights") },
    )
  }

  @Test
  fun characters() = inLibrary {
    importedCharacter("Ada")
    viewModel<LibraryViewModel>().state.keepsContentWhileAway(
      hasContent = { it is LibraryState.Shown },
      whileAway = { importedCharacter("Bea") },
      showsTheChange = { state -> (state as LibraryState.Shown).tiles.map { it.name }.toSet() == setOf("Ada", "Bea") },
    )
  }

  @Test
  fun personas() = inLibrary {
    viewModel<PersonasViewModel>().listing.listKeepsItsRows { createdPersona("Bea") }
  }

  @Test
  fun lorebooks() = inLibrary {
    savedLorebook("Harbour")
    viewModel<LorebooksViewModel>().listing.listKeepsItsRows { savedLorebook("Citadel") }
  }

  @Test
  fun presets() = inLibrary {
    viewModel<PresetsViewModel>().state.keepsContentWhileAway(
      hasContent = { it.listing.loaded != null },
      whileAway = { createdPreset("Vivid") },
      showsTheChange = { state -> state.listing.loaded.orEmpty().size == 2 },
    )
  }

  @Test
  fun regexSets() = inLibrary {
    save(RegexSet(UuidV7IdFactory.newId(), "Status"))
    viewModel<RegexSetsViewModel>().listing.listKeepsItsRows { save(RegexSet(UuidV7IdFactory.newId(), "Clean")) }
  }

  @Test
  fun settings() = inLibrary {
    created("Work")
    viewModel<SettingsViewModel>().state.keepsContentWhileAway(
      hasContent = { it.connections is ConnectionsList.Loaded && it.preferences.shortcutButtons != null },
      whileAway = { created("Home") },
      showsTheChange = { (it.connections as ConnectionsList.Loaded).rows.size == 2 },
    )
  }

  private val ChatUi.pageAllowingScripts: ChatPage?
    get() = state.page?.takeIf { it.display.javaScript.gateAllowed }

  @Test
  fun aChatThatMayRunScripts() = inLibrary(
    module { single<JavaScriptGate> { AllowsScriptsThenNeverAnswersAgain() } },
  ) {
    val id = startedChat()
    val chat = viewModel<ChatViewModel> { parametersOf(SavedStateHandle()) }
    chat.show(id)
    chat.ui.keepsContentWhileAway(
      hasContent = { it.pageAllowingScripts != null },
      whileAway = { rename(id, "Renamed") },
      showsTheChange = { it.pageAllowingScripts?.chat?.title == "Renamed" },
    )
  }

  @Test
  fun aLorebooksPage() = inLibrary {
    val chat = startedChat()
    val id = savedLorebook("Harbour")
    val page = viewModel<LorebookViewModel>()
    page.show(LorebookRoute(id))
    page.state.keepsContentWhileAway(
      hasContent = { it is LorebookPageState.Shown },
      whileAway = { koin.get<LorebookRepository>().attach(id, AttachTarget.Chat(chat)) },
      showsTheChange = { (it as LorebookPageState.Shown).places.chats == 1 },
    )
  }

  @Test
  fun aRegexSetsPageWithAFindThatCannotRun() = inLibrary {
    val broken = blankRegexScript(UuidV7IdFactory.newId()).copy(scriptName = "Broken", findRegex = "/(/g")
    val set = RegexSet(UuidV7IdFactory.newId(), "Status", scripts = listOf(broken))
    save(set)
    val page = viewModel<RegexSetViewModel>()
    page.show(RegexSetRoute(set.id))
    page.state.keepsContentWhileAway(
      hasContent = { it is RegexSetPageState.Shown && it.invalidScriptIds == setOf(broken.id) },
      whileAway = { save(set.copy(name = "Renamed")) },
      showsTheChange = { (it as RegexSetPageState.Shown).stored?.name == "Renamed" },
    )
  }
}
