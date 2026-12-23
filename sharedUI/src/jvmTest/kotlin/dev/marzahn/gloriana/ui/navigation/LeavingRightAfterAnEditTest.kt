package dev.marzahn.gloriana.ui.navigation

import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.ui.connections.ConnectionPageState
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.ConnectionViewModel
import dev.marzahn.gloriana.ui.connections.FormField
import dev.marzahn.gloriana.ui.connections.ModelSettingsState
import dev.marzahn.gloriana.ui.connections.ModelSettingsViewModel
import dev.marzahn.gloriana.ui.connections.PageIntent
import dev.marzahn.gloriana.ui.lorebooks.LorebookEdit
import dev.marzahn.gloriana.ui.lorebooks.LorebookIntent
import dev.marzahn.gloriana.ui.lorebooks.LorebookPageState
import dev.marzahn.gloriana.ui.lorebooks.LorebookSessions
import dev.marzahn.gloriana.ui.lorebooks.LorebookViewModel
import dev.marzahn.gloriana.ui.lorebooks.NewLorebookRoute
import dev.marzahn.gloriana.ui.personas.PersonaIntent
import dev.marzahn.gloriana.ui.personas.PersonaPageState
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.personas.PersonaSessions
import dev.marzahn.gloriana.ui.personas.PersonaViewModel
import dev.marzahn.gloriana.ui.presets.PresetIntent
import dev.marzahn.gloriana.ui.presets.PresetPageState
import dev.marzahn.gloriana.ui.presets.PresetRoute
import dev.marzahn.gloriana.ui.presets.PresetSessions
import dev.marzahn.gloriana.ui.presets.PresetViewModel
import dev.marzahn.gloriana.ui.regexscripts.NewRegexSetRoute
import dev.marzahn.gloriana.ui.regexscripts.RegexSetEdit
import dev.marzahn.gloriana.ui.regexscripts.RegexSetIntent
import dev.marzahn.gloriana.ui.regexscripts.RegexSetPageState
import dev.marzahn.gloriana.ui.regexscripts.RegexSetSessions
import dev.marzahn.gloriana.ui.regexscripts.RegexSetViewModel
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonRoute
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonViewModel
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutEdit
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutIntent
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutPageState
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutSessions
import dev.marzahn.gloriana.ui.settings.summary.SummaryField
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsState
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsViewModel
import dev.marzahn.gloriana.ui.settings.writing.WritingSettingsState
import dev.marzahn.gloriana.ui.settings.writing.WritingSettingsViewModel
import dev.marzahn.gloriana.ui.testing.asksToLeaveRightAfter
import dev.marzahn.gloriana.ui.testing.inLibraryWithMainOnItsOwnThread
import dev.marzahn.gloriana.ui.testing.keepShowing
import dev.marzahn.gloriana.ui.testing.whenIt
import kotlin.test.Test

class LeavingRightAfterAnEditTest {
  private fun opening() = Opening.fresh(UuidV7IdFactory)

  @Test
  fun aShortcutButtonAsks() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<ShortcutButtonViewModel>()
    keepShowing(page.state)
    val sessions = library.koin.get<ShortcutSessions>()
    val route = ShortcutButtonRoute.New(opening())
    page.show(route)
    page.state.whenIt<ShortcutPageState.Shown>()

    asksToLeaveRightAfter({ sessions.current(route).losesEditsOnLeave }) {
      page.on(ShortcutIntent.Edit(ShortcutEdit.SetLabel("O")))
    }
  }

  @Test
  fun aRegexSetAsks() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<RegexSetViewModel>()
    keepShowing(page.state)
    val sessions = library.koin.get<RegexSetSessions>()
    val route = NewRegexSetRoute(opening())
    page.show(route)
    page.state.whenIt<RegexSetPageState.Shown>()

    asksToLeaveRightAfter({ sessions.current(route.edited).losesEditsOnLeave }) {
      page.on(RegexSetIntent.Edit(RegexSetEdit.SetName("S")))
    }
  }

  @Test
  fun aPersonaAsks() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<PersonaViewModel>()
    keepShowing(page.state)
    val sessions = library.koin.get<PersonaSessions>()
    val route = PersonaRoute.Saved(library.createdPersona("Wren").id)
    page.show(route)
    page.state.whenIt<PersonaPageState.Shown>()

    asksToLeaveRightAfter({ sessions.current(route.edited).losesEditsOnLeave }) {
      page.on(PersonaIntent.SetName("Wrena"))
    }
  }

  @Test
  fun aLorebookAsks() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<LorebookViewModel>()
    keepShowing(page.state)
    val sessions = library.koin.get<LorebookSessions>()
    val route = NewLorebookRoute(opening())
    page.show(route)
    page.state.whenIt<LorebookPageState.Shown>()

    asksToLeaveRightAfter({ sessions.current(route.edited).losesEditsOnLeave }) {
      page.on(LorebookIntent.Edit(LorebookEdit.SetName("O")))
    }
  }

  @Test
  fun aPresetAsks() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<PresetViewModel>()
    keepShowing(page.state)
    val sessions = library.koin.get<PresetSessions>()
    val route = PresetRoute(library.createdPreset("Vivid").id)
    page.show(route)
    page.state.whenIt<PresetPageState.Shown>()

    asksToLeaveRightAfter({ sessions.current(route.edited).losesEditsOnLeave }) {
      page.on(PresetIntent.SetName("Vivider"))
    }
  }

  @Test
  fun aConnectionAsks() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<ConnectionViewModel>()
    keepShowing(page.state)
    page.show(ConnectionRoute.Saved(library.created("Work").id))
    page.state.whenIt<ConnectionPageState.Shown>()

    asksToLeaveRightAfter(page::losesEditsOnLeave) {
      page.on(PageIntent.Edit(FormField.Name) { it.copy(name = "Works") })
    }
  }

  @Test
  fun modelSettingsAsk() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<ModelSettingsViewModel>()
    keepShowing(page.state)
    page.state.whenIt<ModelSettingsState.Shown>()

    asksToLeaveRightAfter(page::losesEditsOnLeave) { page.edit(Sampler.TopK, "4") }
  }

  @Test
  fun writingSettingsAsk() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<WritingSettingsViewModel>()
    keepShowing(page.state)
    page.state.whenIt<WritingSettingsState.Shown>()

    asksToLeaveRightAfter(page::losesEditsOnLeave) { page.editPrompt("T") }
  }

  @Test
  fun summarySettingsAsk() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<SummarySettingsViewModel>()
    keepShowing(page.state)
    page.state.whenIt<SummarySettingsState.Shown>()

    asksToLeaveRightAfter(page::losesEditsOnLeave) { page.editText(SummaryField.Text.Prompt, "S") }
  }
}
