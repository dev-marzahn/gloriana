package dev.marzahn.gloriana.ui.di

import dev.marzahn.gloriana.ui.bulkimport.bulkImportUiModule
import dev.marzahn.gloriana.ui.characters.CardImporter
import dev.marzahn.gloriana.ui.characters.CharacterExports
import dev.marzahn.gloriana.ui.characters.CharacterEditing
import dev.marzahn.gloriana.ui.characters.CharacterImports
import dev.marzahn.gloriana.ui.characters.CharacterPageStates
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.characters.CharacterScreen
import dev.marzahn.gloriana.ui.characters.CharacterSessions
import dev.marzahn.gloriana.ui.characters.CharacterViewModel
import dev.marzahn.gloriana.ui.characters.NewCharacterRoute
import dev.marzahn.gloriana.ui.characters.RepositoryCardImporter
import dev.marzahn.gloriana.ui.chats.ChatChoices
import dev.marzahn.gloriana.ui.chats.ChatDeletion
import dev.marzahn.gloriana.ui.chats.ChatDisplaySource
import dev.marzahn.gloriana.ui.chats.ChatDrafts
import dev.marzahn.gloriana.ui.chats.ChatExports
import dev.marzahn.gloriana.ui.chats.ChatKeyUnlock
import dev.marzahn.gloriana.ui.chats.ChatListSource
import dev.marzahn.gloriana.ui.chats.ChatPageSource
import dev.marzahn.gloriana.ui.chats.ChatPanelChoice
import dev.marzahn.gloriana.ui.chats.ChatPicks
import dev.marzahn.gloriana.ui.chats.ChatRenamer
import dev.marzahn.gloriana.ui.chats.ChatRoute
import dev.marzahn.gloriana.ui.chats.ChatScreen
import dev.marzahn.gloriana.ui.chats.ChatSender
import dev.marzahn.gloriana.ui.chats.ChatSettingsWork
import dev.marzahn.gloriana.ui.chats.ChatSpeakers
import dev.marzahn.gloriana.ui.chats.ChatSummaryActions
import dev.marzahn.gloriana.ui.chats.ChatSummaryStatus
import dev.marzahn.gloriana.ui.chats.ChatViewModel
import dev.marzahn.gloriana.ui.chats.ChatsRoute
import dev.marzahn.gloriana.ui.chats.ChatsScreen
import dev.marzahn.gloriana.ui.chats.ChatsViewModel
import dev.marzahn.gloriana.ui.chats.ComposerImpersonation
import dev.marzahn.gloriana.ui.chats.ComposerImprovement
import dev.marzahn.gloriana.ui.chats.ComposerWriting
import dev.marzahn.gloriana.ui.chats.JavaScriptPolicySource
import dev.marzahn.gloriana.ui.chats.LibraryChatList
import dev.marzahn.gloriana.ui.chats.MessageChanges
import dev.marzahn.gloriana.ui.chats.MessageEditing
import dev.marzahn.gloriana.ui.chats.MessageRecalls
import dev.marzahn.gloriana.ui.chats.MessageSaves
import dev.marzahn.gloriana.ui.chats.MessageWork
import dev.marzahn.gloriana.ui.chats.PersonaPickerItems
import dev.marzahn.gloriana.ui.chats.ShownChat
import dev.marzahn.gloriana.ui.chats.ShownMessagesSource
import dev.marzahn.gloriana.ui.chats.StartChatViewModel
import dev.marzahn.gloriana.ui.chats.SummaryWarningDismissals
import dev.marzahn.gloriana.ui.connections.ConnectionCommands
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.ConnectionScreen
import dev.marzahn.gloriana.ui.connections.ConnectionSessions
import dev.marzahn.gloriana.ui.connections.ConnectionViewModel
import dev.marzahn.gloriana.ui.connections.KeysGateViewModel
import dev.marzahn.gloriana.ui.connections.ModelSettingsRoute
import dev.marzahn.gloriana.ui.connections.ModelSettingsScreen
import dev.marzahn.gloriana.ui.connections.ModelSettingsSessions
import dev.marzahn.gloriana.ui.connections.ModelSettingsViewModel
import dev.marzahn.gloriana.ui.connections.PassphraseRoute
import dev.marzahn.gloriana.ui.connections.PassphraseScreen
import dev.marzahn.gloriana.ui.connections.PassphraseViewModel
import dev.marzahn.gloriana.ui.connections.connectionsUiModule
import dev.marzahn.gloriana.ui.contextlog.contextLogUiModule
import dev.marzahn.gloriana.ui.files.ActiveImports
import dev.marzahn.gloriana.ui.files.FilePickerFactory
import dev.marzahn.gloriana.ui.files.FolderPickerFactory
import dev.marzahn.gloriana.ui.files.PlatformFilePickerFactory
import dev.marzahn.gloriana.ui.files.PlatformFolderPickerFactory
import dev.marzahn.gloriana.ui.folders.LibraryOrganiser
import dev.marzahn.gloriana.ui.janitor.signin.janitorSignInUiModule
import dev.marzahn.gloriana.ui.images.writtenImagesModule
import dev.marzahn.gloriana.ui.janitor.janitorUiModule
import dev.marzahn.gloriana.ui.library.CharacterLibraryReads
import dev.marzahn.gloriana.ui.library.LibraryRoute
import dev.marzahn.gloriana.ui.library.LibraryScreen
import dev.marzahn.gloriana.ui.library.LibraryViewModel
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebookEdits
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebookSource
import dev.marzahn.gloriana.ui.lorebooks.lorebooksUiModule
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.QuitRequests
import dev.marzahn.gloriana.ui.personas.PersonaChoices
import dev.marzahn.gloriana.ui.personas.personasUiModule
import dev.marzahn.gloriana.ui.settings.shortcuts.shortcutsUiModule
import dev.marzahn.gloriana.ui.settings.summary.summarySettingsUiModule
import dev.marzahn.gloriana.ui.settings.tavo.tavoImportUiModule
import dev.marzahn.gloriana.ui.settings.writing.writingSettingsUiModule
import dev.marzahn.gloriana.ui.presets.presetsUiModule
import dev.marzahn.gloriana.ui.regexscripts.regexSetsUiModule
import dev.marzahn.gloriana.ui.rendering.pipeline.DisplayRegex
import dev.marzahn.gloriana.ui.rendering.pipeline.LibraryDisplayRegex
import dev.marzahn.gloriana.logic.chat.GreetingEjsChecker
import dev.marzahn.gloriana.ui.rendering.pipeline.GreetingEjsCheck
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RepositoryTierOverrides
import dev.marzahn.gloriana.ui.rendering.pipeline.TierOverrides
import dev.marzahn.gloriana.ui.rendering.web.snapshots.snapshotsUiModule
import dev.marzahn.gloriana.ui.settings.SettingsRoute
import dev.marzahn.gloriana.ui.settings.SettingsScreen
import dev.marzahn.gloriana.ui.settings.SettingsViewModel
import dev.marzahn.gloriana.ui.settings.settingsUiModule
import dev.marzahn.gloriana.ui.setup.setupUiModule
import dev.marzahn.gloriana.ui.summary.summaryUiModule
import dev.marzahn.gloriana.ui.tasks.NoticeTaps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.KoinApplication
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.annotation.KoinViewModelScopeApi
import org.koin.core.option.viewModelScopeFactory
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.factory
import org.koin.plugin.module.dsl.scoped
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinViewModelScopeApi::class)
fun KoinApplication.scopePerViewModel() = options(viewModelScopeFactory())

@OptIn(KoinExperimentalAPI::class)
val uiModule = module {
  includes(
    presetsUiModule,
    personasUiModule,
    lorebooksUiModule,
    regexSetsUiModule,
    shortcutsUiModule,
    summarySettingsUiModule,
    writingSettingsUiModule,
    tavoImportUiModule,
    bulkImportUiModule,
    summaryUiModule,
    setupUiModule,
    connectionsUiModule,
    settingsUiModule,
    contextLogUiModule,
    writtenImagesModule,
    snapshotsUiModule,
    janitorUiModule,
    janitorSignInUiModule,
  )
  single<AppMessages>()
  single<ActiveImports>()
  single<FilePickerFactory> { PlatformFilePickerFactory }
  single<FolderPickerFactory> { PlatformFolderPickerFactory }
  single<QuitRequests>()
  single<ConnectionCommands>()
  single<ConnectionSessions>()
  single<ModelSettingsSessions>()
  single<RepositoryCardImporter>() bind CardImporter::class
  single<CharacterImports>()
  single<CharacterExports>()
  single<CharacterSessions>()
  single<CharacterEditing>()
  factory<CharacterPageStates>()
  factory<CharacterLibraryReads>()
  single<LibraryOrganiser>()
  single<NoticeTaps>()
  single<PersonaChoices>() bind PersonaPickerItems::class
  single<ChatChoices>()
  single<ChatDrafts>()
  single<ChatExports>()
  single<ChatPanelChoice>()
  single<ChatLorebookEdits>()
  single<ChatLorebookSource>()
  single<SummaryWarningDismissals>()
  single<ChatSpeakers>()
  single<ShownMessagesSource>()
  single<ChatSummaryStatus>()
  single<ChatSummaryActions>()
  single<JavaScriptPolicySource>()
  single<ChatDisplaySource>()
  single<ChatPageSource>()
  single<MessageSaves>()
  scope<ChatViewModel> {
    scoped<CoroutineScope> { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    scoped<ShownChat>()
    scoped<ChatKeyUnlock>()
    scoped<ChatPicks>()
    scoped<ChatSender>()
    scoped<ChatRenamer>()
    scoped<ChatDeletion>()
    scoped<ChatSettingsWork>()
    scoped<MessageEditing>()
    scoped<MessageRecalls>()
    scoped<MessageChanges>()
    scoped<ComposerImpersonation>()
    scoped<ComposerImprovement>()
    scoped<ComposerWriting>()
    scoped<MessageWork>()
    viewModel<ChatViewModel>()
  }
  single<TierOverrides> { RepositoryTierOverrides(get()) }
  single<GreetingEjsCheck> {
    val checker: GreetingEjsChecker = get()
    GreetingEjsCheck(checker::hasError)
  }
  single { MessagePipeline(displayRegex = get(), overrides = get(), greetingEjs = get()) }
  single<LibraryChatList>() bind ChatListSource::class
  single<LibraryDisplayRegex>() bind DisplayRegex::class
  viewModel<ChatsViewModel>()
  viewModel<StartChatViewModel>()
  viewModel<LibraryViewModel>()
  viewModel<CharacterViewModel>()
  viewModel<SettingsViewModel>()
  viewModel<ConnectionViewModel>()
  viewModel<ModelSettingsViewModel>()
  viewModel<PassphraseViewModel>()
  viewModel<KeysGateViewModel>()
  navigation<ChatsRoute> { ChatsScreen() }
  navigation<ChatRoute> { route -> ChatScreen(route) }
  navigation<LibraryRoute> { LibraryScreen() }
  navigation<CharacterRoute> { route -> CharacterScreen(route) }
  navigation<NewCharacterRoute> { route -> CharacterScreen(route) }
  navigation<SettingsRoute> { SettingsScreen() }
  navigation<ConnectionRoute.Saved> { route -> ConnectionScreen(route) }
  navigation<ConnectionRoute.New> { route -> ConnectionScreen(route) }
  navigation<ModelSettingsRoute> { ModelSettingsScreen() }
  navigation<PassphraseRoute> { PassphraseScreen() }
}
