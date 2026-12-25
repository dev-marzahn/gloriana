package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.characters.openCharacterFromChat
import dev.marzahn.gloriana.ui.connections.AfterSave
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.NewConnectionStart
import dev.marzahn.gloriana.ui.connections.openConnection
import dev.marzahn.gloriana.ui.connections.openConnectionFromChat
import dev.marzahn.gloriana.ui.contextlog.ContextLogRoute
import dev.marzahn.gloriana.ui.contextlog.LogOpenedFrom
import dev.marzahn.gloriana.ui.contextlog.openContextLog
import dev.marzahn.gloriana.ui.contextlog.openContextLogs
import dev.marzahn.gloriana.ui.lorebooks.openLorebookFromChat
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.personas.openPersonaFromChat
import dev.marzahn.gloriana.ui.presets.openPreset
import dev.marzahn.gloriana.ui.presets.openPresetFromChat
import dev.marzahn.gloriana.ui.regexscripts.openRegexSetFromChat
import dev.marzahn.gloriana.ui.settings.shortcuts.openShortcutButtons
import dev.marzahn.gloriana.ui.settings.summary.openSummarySettingsFromChat
import dev.marzahn.gloriana.ui.settings.writing.openWritingSettingsFromChat
import dev.marzahn.gloriana.ui.summary.openSummary
import kotlin.uuid.Uuid

internal class ChatNavigation(
  private val id: Uuid,
  private val navigator: ShellNavigator,
  private val ids: IdFactory,
  val leaving: (() -> Unit) -> Unit,
  private val on: (ChatIntent) -> Unit,
  private val chooseExport: () -> Unit,
) {
  fun back() = navigator.pop(Destination.Chats)

  fun open(target: ChatTarget) = when (target) {
    ChatTarget.ExportFile -> chooseExport()
    ChatTarget.NewConnection -> openNewConnection()
    is ChatTarget.Page -> leaving { openPage(target) }
  }

  private fun openNewConnection() {
    val form = ConnectionRoute.New(NewConnectionStart.FromNothing, Opening.fresh(ids), AfterSave.UseInChat(id))
    on(ChatIntent.CreateConnection(form))
    leaving { navigator.openConnection(form) }
  }

  private fun openPage(page: ChatTarget.Page) = when (page) {
    is ChatTarget.Character -> navigator.openCharacterFromChat(page.id)
    is ChatTarget.Choice -> openChoice(page)
    is ChatTarget.PresetInLibrary -> navigator.openPreset(page.id)
    is ChatTarget.Lorebook -> navigator.openLorebookFromChat(page.id)
    is ChatTarget.RegexSet -> navigator.openRegexSetFromChat(page.id)
    is ChatTarget.Log -> navigator.openContextLog(ContextLogRoute(id, page.id, LogOpenedFrom.Chat))
    ChatTarget.Logs -> navigator.openContextLogs(id)
    ChatTarget.Summary -> navigator.openSummary(id)
    ChatTarget.SummarySettings -> navigator.openSummarySettingsFromChat()
    ChatTarget.WritingSettings -> navigator.openWritingSettingsFromChat()
    ChatTarget.ShortcutButtons -> navigator.openShortcutButtons()
  }

  private fun openChoice(choice: ChatTarget.Choice) = when (choice.kind) {
    PickerKind.Persona -> navigator.openPersonaFromChat(choice.id)
    PickerKind.Connection -> navigator.openConnectionFromChat(choice.id)
    PickerKind.Preset -> navigator.openPresetFromChat(choice.id)
  }
}
