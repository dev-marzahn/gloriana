package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.chat.Greeting
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.connection.api.SentValue
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.folders.FolderDeletePreview
import dev.marzahn.gloriana.logic.janitor.JanitorResult
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.presets.OfferChoice
import dev.marzahn.gloriana.logic.presets.PresetSamplers
import dev.marzahn.gloriana.logic.presets.SamplerChange
import dev.marzahn.gloriana.logic.presets.SamplerDifference
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.ImportState
import dev.marzahn.gloriana.ui.chats.ChatAsk
import dev.marzahn.gloriana.ui.chats.ChatAskShown
import dev.marzahn.gloriana.ui.chats.ChoiceLists
import dev.marzahn.gloriana.ui.chats.MessageEdit
import dev.marzahn.gloriana.ui.chats.MessageEditor
import dev.marzahn.gloriana.ui.chats.Picks
import dev.marzahn.gloriana.ui.chats.StartChatActions
import dev.marzahn.gloriana.ui.chats.StartChatContent
import dev.marzahn.gloriana.ui.chats.StartChatState
import dev.marzahn.gloriana.ui.chats.StartCharacter
import dev.marzahn.gloriana.ui.chats.StartPicks
import dev.marzahn.gloriana.ui.chats.testChatPage
import dev.marzahn.gloriana.ui.chats.testChatPageActions
import dev.marzahn.gloriana.ui.connections.ChangePassphrase
import dev.marzahn.gloriana.ui.connections.ConnectionContent
import dev.marzahn.gloriana.ui.connections.ConnectionPageActions
import dev.marzahn.gloriana.ui.connections.EntryStep
import dev.marzahn.gloriana.ui.connections.FocusRequesters
import dev.marzahn.gloriana.ui.connections.NewPassphraseEntry
import dev.marzahn.gloriana.ui.connections.PageActivity
import dev.marzahn.gloriana.ui.connections.PageSheets
import dev.marzahn.gloriana.ui.connections.PassphraseContent
import dev.marzahn.gloriana.ui.connections.UnlockButton
import dev.marzahn.gloriana.ui.connections.UnlockEntry
import dev.marzahn.gloriana.ui.connections.UnlockStep
import dev.marzahn.gloriana.ui.connections.testConnectionPage
import dev.marzahn.gloriana.ui.folders.DeleteFolderConfirmation
import dev.marzahn.gloriana.ui.folders.NewFolderSheet
import dev.marzahn.gloriana.ui.folders.RenameFolderSheet
import dev.marzahn.gloriana.ui.janitor.JanitorPreviewDialogState
import dev.marzahn.gloriana.ui.janitor.JanitorPreviewSheet
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.presets.SamplerOfferSheet
import dev.marzahn.gloriana.ui.presets.SamplerOfferState
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_delete_personas_part
import dev.marzahn.gloriana.ui.setup.NameEntry
import dev.marzahn.gloriana.ui.setup.SetupCharacters
import dev.marzahn.gloriana.ui.setup.SetupFrameActions
import dev.marzahn.gloriana.ui.setup.SetupLibrary
import dev.marzahn.gloriana.ui.setup.SetupState
import dev.marzahn.gloriana.ui.setup.SetupStep
import dev.marzahn.gloriana.ui.setup.YouStep
import dev.marzahn.gloriana.ui.summary.SnippetEdit
import dev.marzahn.gloriana.ui.summary.SnippetEditor
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class BusyButtonsTest {
  private class BusyCase(val screen: String, val label: String, val content: @Composable (busy: Boolean) -> Unit)

  private val folder = Folder(Uuid.random(), LibraryItemKind.Persona, "Travelers", parentId = null)
  private val chatPage = testChatPage()
  private val messageId = Uuid.random()
  private val snippetId = Uuid.random()
  private val connectionFocus = FocusRequesters()

  private val withAnIcon = listOf(
    BusyCase("a page", "Save") { SaveButton(saving = it, enabled = !it, onSave = {}) },
    BusyCase("the message editor", "Save") {
      MessageEditor(MessageEdit(messageId, original = "Pier", typed = "Quay", saving = it, empty = false), on = {})
    },
    BusyCase("the Snippet editor", "Save") {
      SnippetEditor(SnippetEdit(snippetId, savedText = "Pier", typed = "Quay", saving = it), onIntent = {})
    },
    BusyCase("a Connection", "Test") { busy ->
      ConnectionContent(
        testConnectionPage(if (busy) PageActivity.Testing else PageActivity.Idle),
        PageBack("Settings", onBack = {}),
        ConnectionPageActions(onBack = {}, onIntent = {}),
        connectionFocus,
        folds = null,
      )
    },
    BusyCase("Unlock", "Unlock") {
      UnlockButton(UnlockEntry(step = if (it) UnlockStep.Checking else UnlockStep.Typing), onUnlock = {})
    },
    BusyCase("Rename chat", "Rename") { ChatAskShown(ChatAsk.Rename(saving = it), chatPage, testChatPageActions) },
    BusyCase("Rename Folder", "Rename") {
      RenameFolderSheet("Travelers", error = null, busy = it, onNameChange = {}, onRename = {}, onDismiss = {})
    },
    BusyCase("New Folder", "Make Folder") {
      NewFolderSheet("In Personas", error = null, busy = it, onNameChange = {}, onCreate = {}, onDismiss = {})
    },
    BusyCase("Start a chat", "Start") { StartAChat(starting = it) },
    BusyCase("first setup's You", "Next") { NameStep(saving = it) },
    BusyCase("the Passphrase page", "Change passphrase") {
      PassphraseContent(ChangePassphrase(entry = passphraseEntry(it)), onBack = {}, onIntent = {})
    },
    BusyCase("Set a passphrase", "Set passphrase and save") {
      PageSheets(testConnectionPage(PageActivity.SettingPassphrase(passphraseEntry(it))), onIntent = {})
    },
    BusyCase("a JanitorAI preview", "Import") { JanitorCard(importing = it) },
    BusyCase("a Preset's sampler offer", "Copy 1 value") {
      SamplerOfferSheet(samplerOffer(copying = it), onPick = {}, onCopy = {}, onDecline = {})
    },
  )

  @TestFactory
  fun aBusyButtonWithAnIconKeepsItsLabelAndWidthAndSaysItIsInProgress(): List<DynamicTest> =
    withAnIcon.map { case ->
      DynamicTest.dynamicTest("${case.label} on ${case.screen}") {
        runComposeUiTest {
          var busy by mutableStateOf(false)
          setContent { GlorianaTheme(WidthClass.Expanded) { case.content(busy) } }
          val button = onNode(hasText(case.label) and hasClickAction())
          val restWidth = button.getBoundsInRoot().width

          busy = true
          waitForIdle()

          button.assertIsNotEnabled().assert(hasStateDescription("In progress"))
          assertEquals(restWidth, button.getBoundsInRoot().width)
        }
      }
    }

  @Test
  fun deletingAFolderSaysSoOnItsButton() = runComposeUiTest {
    val preview = FolderDeletePreview(
      folder = folder,
      parentName = null,
      directItemCount = 1,
      directFolderCount = 0,
      renames = emptyList(),
    )
    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        DeleteFolderConfirmation(
          preview,
          Res.plurals.folder_delete_personas_part,
          onConfirm = {},
          onDismiss = {},
          busy = true,
        )
      }
    }
    onNode(hasText("Deleting…") and hasClickAction()).assertIsNotEnabled()
  }

  @Test
  fun deletingAChatSaysSoOnItsButton() = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        ChatAskShown(ChatAsk.ConfirmDelete(busy = true), chatPage, testChatPageActions)
      }
    }
    onNode(hasText("Deleting…") and hasClickAction()).assertIsNotEnabled()
  }

  private fun passphraseEntry(busy: Boolean) =
    NewPassphraseEntry(step = if (busy) EntryStep.Busy else EntryStep.Typing)

  private val connection = OfferChoice(Uuid.random(), "Harbour", ApiFormat.OpenAiChatCompletions, isDefault = true)

  private fun samplerOffer(copying: Boolean) = SamplerOfferState(
    presetId = Uuid.NIL,
    presetName = "Vivid",
    fileName = "Vivid.json",
    samplers = PresetSamplers.of(),
    credentialsSkipped = false,
    choices = listOf(connection),
    picked = connection,
    difference = SamplerDifference(
      connection.id,
      listOf(SamplerChange(Sampler.Temperature, presetValue = 0.7, sentNow = SentValue.NotSet)),
      notCopied = emptyList(),
    ),
    copying = copying,
  )

  @Composable
  private fun StartAChat(starting: Boolean) {
    val state = StartChatState.Ready(
      character = StartCharacter(Uuid.NIL, "Ada", listOf("Hello.")),
      lists = ChoiceLists(personas = emptyList(), presets = emptyList(), connections = emptyList()),
      picks = StartPicks(Picks(personaId = Uuid.NIL, presetId = Uuid.NIL, connectionId = null), Greeting.First),
      starting = starting,
      note = null,
      knownNames = emptyMap(),
    )
    Column { StartChatContent(state, StartChatActions(onPickerOpen = {}, onStart = {}, onCancel = {})) }
  }

  @Composable
  private fun NameStep(saving: Boolean) {
    val state = SetupState.Shown(
      step = SetupStep.You,
      library = SetupLibrary(connection = null, characters = SetupCharacters.None, personaName = "User"),
      imports = ImportState(),
      resumed = false,
      name = NameEntry(saving = saving),
      picked = null,
    )
    YouStep(state, onIntent = {}, SetupFrameActions(onBack = {}, onSkipSetup = {}, onSkipStep = {}))
  }

  @Composable
  private fun JanitorCard(importing: Boolean) {
    val card = JanitorResult(
      id = "c-1",
      name = "Ada",
      creatorName = "Wren",
      creatorId = "u-1",
      description = "",
      avatarUrl = null,
      tags = emptyList(),
      isNsfw = false,
      totalTokens = 500,
      chatCount = 10,
      messageCount = 100,
    )
    CompositionLocalProvider(LocalShellNavigator provides rememberShellNavigator(Destination.Library)) {
      JanitorPreviewSheet(
        preview = JanitorPreviewDialogState(card, loadingDetails = false),
        signedIn = true,
        importingThisCard = importing,
        anyImportRunning = importing,
        failure = null,
        keysUnreadable = false,
        notice = null,
        fetchAvatar = { null },
        onImport = {},
        onSignIn = {},
        onConsumeNotice = {},
        onDismiss = {},
      )
    }
  }
}
