package dev.marzahn.gloriana.ui.settings.writing

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.writing.WritingSettings
import dev.marzahn.gloriana.logic.writing.WritingSettingsProblem
import dev.marzahn.gloriana.logic.writing.WritingSettingsSave
import dev.marzahn.gloriana.logic.writing.WritingSettingsStore
import dev.marzahn.gloriana.ui.chats.PickerItem
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_writing_settings_saved
import dev.marzahn.gloriana.ui.settings.ConnectionSettingsAdapter
import dev.marzahn.gloriana.ui.settings.ConnectionSettingsPageContent
import dev.marzahn.gloriana.ui.settings.ConnectionSettingsViewModel
import dev.marzahn.gloriana.ui.settings.SettingsPageSessions
import dev.marzahn.gloriana.ui.settings.SettingsSaveOutcome
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedCopy

private val FocusOrder = listOf(
  WritingSettingsProblem.ConnectionMissing,
  WritingSettingsProblem.Prompt,
)

private sealed interface WritingEdit : DraftEdit<WritingSettings> {
  data class SetConnection(val connection: ConnectionPick) : WritingEdit {
    override fun applied(to: WritingSettings) = to.copy(connection = connection)

    override fun replaces(earlier: DraftEdit<WritingSettings>) = earlier is SetConnection
  }

  data class SetPrompt(val prompt: String) : WritingEdit {
    override fun applied(to: WritingSettings) = to.copy(prompt = prompt)

    override fun replaces(earlier: DraftEdit<WritingSettings>) = earlier is SetPrompt
  }

  data object UseDefaults : WritingEdit {
    override fun applied(to: WritingSettings) = WritingSettings()

    override fun replaces(earlier: DraftEdit<WritingSettings>) = true
  }
}

sealed interface WritingSettingsState {
  data object Loading : WritingSettingsState

  data object CouldNotLoad : WritingSettingsState

  data class Shown(
    override val unsaved: UnsavedCopy<WritingSettings>,
    val connections: List<PickerItem> = emptyList(),
    val errors: Set<WritingSettingsProblem> = emptySet(),
    override val note: SaveFailure? = null,
  ) : WritingSettingsState,
    ConnectionSettingsPageContent<WritingSettings, Set<WritingSettingsProblem>, Shown> {
    override val hasErrors: Boolean get() = errors.isNotEmpty()

    val canUseDefaults: Boolean get() = unsaved.draft != WritingSettings()

    override fun withUnsaved(unsaved: UnsavedCopy<WritingSettings>) = copy(unsaved = unsaved)

    override fun withNote(note: SaveFailure?) = copy(note = note)

    override fun withConnections(connections: List<PickerItem>) = copy(connections = connections)

    override fun withErrors(errors: Set<WritingSettingsProblem>) = copy(errors = errors)

    override fun withoutErrors() = copy(errors = emptySet())
  }
}

class WritingSettingsSessions : SettingsPageSessions<WritingSettings, WritingSettingsState.Shown>()

private class WritingSettingsAdapter(
  private val store: WritingSettingsStore,
) : ConnectionSettingsAdapter<
  WritingSettings,
  WritingSettings,
  WritingSettingsState,
  WritingSettingsState.Shown,
  Set<WritingSettingsProblem>,
  WritingSettingsProblem,
  > {
  override val loading = WritingSettingsState.Loading
  override val failed = WritingSettingsState.CouldNotLoad
  override val savedMessage = Res.string.snack_writing_settings_saved

  override fun observe() = store.observe()

  override fun toDraft(stored: WritingSettings) = stored

  override fun page(unsaved: UnsavedCopy<WritingSettings>, connections: List<PickerItem>) =
    WritingSettingsState.Shown(unsaved, connections)

  override fun shown(page: WritingSettingsState.Shown) = page

  override fun refusal(draft: WritingSettings) = draft.problems().takeIf { it.isNotEmpty() }

  override fun firstFocus(errors: Set<WritingSettingsProblem>) = FocusOrder.firstOrNull { it in errors }

  override suspend fun persist(draft: WritingSettings) = when (val result = store.save(draft)) {
    WritingSettingsSave.Saved -> SettingsSaveOutcome.Saved(draft)
    is WritingSettingsSave.Refused -> SettingsSaveOutcome.Refused(result.problems)
    WritingSettingsSave.StorageFull -> SettingsSaveOutcome.StorageFull
    WritingSettingsSave.Failed -> SettingsSaveOutcome.Failed
  }
}

class WritingSettingsViewModel(
  store: WritingSettingsStore,
  connections: ConnectionRepository,
  connectionLookup: ConnectionLookup,
  messages: AppMessages,
  outlivingPage: ApplicationScope,
  sessions: WritingSettingsSessions,
) : ConnectionSettingsViewModel<
  WritingSettings,
  WritingSettings,
  WritingSettingsState,
  WritingSettingsState.Shown,
  Set<WritingSettingsProblem>,
  WritingSettingsProblem,
  >(
  connections = connections,
  connectionLookup = connectionLookup,
  messages = messages,
  outlivingPage = outlivingPage,
  sessions = sessions,
  adapter = WritingSettingsAdapter(store),
) {
  fun editPrompt(prompt: String) = update { shown ->
    shown.copy(
      unsaved = shown.unsaved.edited(WritingEdit.SetPrompt(prompt)),
      errors = shown.errors - WritingSettingsProblem.Prompt,
      note = null,
    )
  }

  fun pickConnection(connection: ConnectionPick) = update { shown ->
    shown.copy(
      unsaved = shown.unsaved.edited(WritingEdit.SetConnection(connection)),
      errors = shown.errors - WritingSettingsProblem.ConnectionMissing,
      note = null,
    )
  }

  fun useDefaults() = update { shown ->
    shown.copy(
      unsaved = shown.unsaved.edited(WritingEdit.UseDefaults),
      errors = emptySet(),
      note = null,
    )
  }
}
