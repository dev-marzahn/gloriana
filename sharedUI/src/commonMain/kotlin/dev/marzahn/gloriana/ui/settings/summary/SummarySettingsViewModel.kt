package dev.marzahn.gloriana.ui.settings.summary

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsSave
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.ui.chats.PickerItem
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_summary_settings_saved
import dev.marzahn.gloriana.ui.settings.ConnectionSettingsAdapter
import dev.marzahn.gloriana.ui.settings.ConnectionSettingsPageContent
import dev.marzahn.gloriana.ui.settings.ConnectionSettingsViewModel
import dev.marzahn.gloriana.ui.settings.SettingsPageSessions
import dev.marzahn.gloriana.ui.settings.SettingsSaveOutcome
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedCopy

sealed interface SummarySettingsState {
  data object Loading : SummarySettingsState

  data object CouldNotLoad : SummarySettingsState

  data class Shown(
    override val unsaved: UnsavedCopy<SummarySettingsDraft>,
    val connections: List<PickerItem> = emptyList(),
    val errors: Map<SummaryField, SummaryFieldError> = emptyMap(),
    override val note: SaveFailure? = null,
  ) : SummarySettingsState,
    ConnectionSettingsPageContent<SummarySettingsDraft, Map<SummaryField, SummaryFieldError>, Shown> {
    override val hasErrors: Boolean get() = errors.isNotEmpty()

    val canUseDefaults: Boolean get() = !unsaved.draft.sameAs(SummarySettingsDraft.Defaults)

    override fun withUnsaved(unsaved: UnsavedCopy<SummarySettingsDraft>) = copy(unsaved = unsaved)

    override fun withNote(note: SaveFailure?) = copy(note = note)

    override fun withConnections(connections: List<PickerItem>) = copy(connections = connections)

    override fun withErrors(errors: Map<SummaryField, SummaryFieldError>) = copy(errors = errors)

    override fun withoutErrors() = copy(errors = emptyMap())
  }
}

class SummarySettingsSessions : SettingsPageSessions<SummarySettingsDraft, SummarySettingsState.Shown>()

private class SummarySettingsAdapter(
  private val store: SummarySettingsStore,
) : ConnectionSettingsAdapter<
  SummarySettings,
  SummarySettingsDraft,
  SummarySettingsState,
  SummarySettingsState.Shown,
  Map<SummaryField, SummaryFieldError>,
  SummaryField,
  > {
  override val loading = SummarySettingsState.Loading
  override val failed = SummarySettingsState.CouldNotLoad
  override val savedMessage = Res.string.snack_summary_settings_saved

  override fun observe() = store.observe()

  override fun toDraft(stored: SummarySettings) = SummarySettingsDraft.of(stored)

  override fun sameDraft(first: SummarySettingsDraft, second: SummarySettingsDraft) = first.sameAs(second)

  override fun page(unsaved: UnsavedCopy<SummarySettingsDraft>, connections: List<PickerItem>) =
    SummarySettingsState.Shown(unsaved, connections)

  override fun shown(page: SummarySettingsState.Shown) = page

  override fun refusal(draft: SummarySettingsDraft) = (draft.parse() as? ParsedSummary.Invalid)?.errors

  override fun firstFocus(errors: Map<SummaryField, SummaryFieldError>) =
    SummaryField.focusOrder.firstOrNull { it in errors }

  override suspend fun persist(draft: SummarySettingsDraft): SettingsSaveOutcome<
    SummarySettingsDraft,
    Map<SummaryField, SummaryFieldError>,
    > {
    val settings = when (val parsed = draft.parse()) {
      is ParsedSummary.Valid -> parsed.settings
      is ParsedSummary.Invalid -> return SettingsSaveOutcome.Refused(parsed.errors)
    }
    return when (val result = store.save(settings)) {
      SummarySettingsSave.Saved -> SettingsSaveOutcome.Saved(SummarySettingsDraft.of(settings))
      is SummarySettingsSave.Refused -> {
        val validLayerSize = settings.layerSize.takeIf { it in SummarySettings.LAYER_SIZE_RANGE }
        SettingsSaveOutcome.Refused(result.problems.toFieldErrors(validLayerSize))
      }
      SummarySettingsSave.StorageFull -> SettingsSaveOutcome.StorageFull
      SummarySettingsSave.Failed -> SettingsSaveOutcome.Failed
    }
  }
}

class SummarySettingsViewModel(
  store: SummarySettingsStore,
  connections: ConnectionRepository,
  connectionLookup: ConnectionLookup,
  messages: AppMessages,
  outlivingPage: ApplicationScope,
  sessions: SummarySettingsSessions,
) : ConnectionSettingsViewModel<
  SummarySettings,
  SummarySettingsDraft,
  SummarySettingsState,
  SummarySettingsState.Shown,
  Map<SummaryField, SummaryFieldError>,
  SummaryField,
  >(
  connections = connections,
  connectionLookup = connectionLookup,
  messages = messages,
  outlivingPage = outlivingPage,
  sessions = sessions,
  adapter = SummarySettingsAdapter(store),
) {
  fun editText(field: SummaryField.Text, text: String) = update { shown ->
    val nextUnsaved = shown.unsaved.edited(SummaryEdit.SetText(field, text))
    val remainingErrors = if (shown.errors.isEmpty()) {
      emptyMap()
    } else {
      val parsedErrors = (nextUnsaved.draft.parse() as? ParsedSummary.Invalid)?.errors.orEmpty()
      val keptTextErrors = parsedErrors.filterKeys { it in shown.errors && it != field }
      val keptConnectionError = shown.errors.filterKeys { it == SummaryField.Connection }
      keptConnectionError + keptTextErrors
    }
    shown.copy(unsaved = nextUnsaved, errors = remainingErrors, note = null)
  }

  fun pickConnection(connection: ConnectionPick) = update { shown ->
    shown.copy(
      unsaved = shown.unsaved.edited(SummaryEdit.SetConnection(connection)),
      errors = shown.errors - SummaryField.Connection,
      note = null,
    )
  }

  fun useDefaults() = update { shown ->
    shown.copy(
      unsaved = shown.unsaved.edited(SummaryEdit.UseDefaults),
      errors = emptyMap(),
      note = null,
    )
  }
}
