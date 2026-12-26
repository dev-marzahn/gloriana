package dev.marzahn.gloriana.ui.components

import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.ui.chats.ChatChoices
import dev.marzahn.gloriana.ui.chats.PersonaPickerItems
import dev.marzahn.gloriana.ui.connections.ConnectionPageState
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.ConnectionViewModel
import dev.marzahn.gloriana.ui.personas.PersonaPageState
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.personas.PersonaViewModel
import dev.marzahn.gloriana.ui.settings.ConnectionRowState
import dev.marzahn.gloriana.ui.settings.ConnectionsList
import dev.marzahn.gloriana.ui.settings.SettingsViewModel
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsState
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsViewModel
import dev.marzahn.gloriana.ui.setup.SetupState
import dev.marzahn.gloriana.ui.setup.SetupViewModel
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.koin.core.parameter.parametersOf
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultMarkRuleTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  @Test
  fun markedDefaultIdHidesSoleDefaultAndKeepsDuplicateOrOtherName() {
    val first = Uuid.random()
    val second = Uuid.random()

    assertNull(listOf(first to " Default ").markedDefaultId(first, { it.first }, { it.second }))
    assertEquals(
      first,
      listOf(first to "Default", second to "default").markedDefaultId(first, { it.first }, { it.second }),
    )
    assertEquals(first, listOf(first to "Custom").markedDefaultId(first, { it.first }, { it.second }))
    assertNull(listOf(first to "Custom").markedDefaultId(null, { it.first }, { it.second }))
  }

  @Test
  fun personaPageAndPickerApplyTheDefaultMarkRule() = LiveLibrary.use { library ->
    runBlocking {
      val defaultPersona = library.createdPersona("Default")
      library.koin.get<PersonaRepository>().makeDefault(defaultPersona.id)
      val page = library.viewModel<PersonaViewModel>()
      val picker = library.koin.get<PersonaPickerItems>()
      launch(Dispatchers.Main) { page.state.collect {} }
      page.show(PersonaRoute.Saved(defaultPersona.id))

      val solePage = withTimeout(WAIT_MILLIS) {
        page.state.filterIsInstance<PersonaPageState.Shown>().first { it.isDefault }
      }
      assertFalse(solePage.showDefaultMark)

      val solePicker = withTimeout(WAIT_MILLIS) {
        picker.items.first { items -> items.any { it.id == defaultPersona.id } }
      }
      assertFalse(solePicker.single { it.id == defaultPersona.id }.showDefaultMark)

      val duplicate = library.createdPersona(" default ")
      val duplicatePage = withTimeout(WAIT_MILLIS) {
        page.state.filterIsInstance<PersonaPageState.Shown>().first { it.isDefault && it.showDefaultMark }
      }
      assertTrue(duplicatePage.showDefaultMark)

      val duplicatePicker = withTimeout(WAIT_MILLIS) {
        picker.items.first { items -> items.any { it.id == duplicate.id } }
      }
      assertTrue(duplicatePicker.single { it.id == defaultPersona.id }.showDefaultMark)
      assertFalse(duplicatePicker.single { it.id == duplicate.id }.showDefaultMark)
      coroutineContext.cancelChildren()
    }
  }

  private suspend fun SettingsViewModel.connectionRows(until: (List<ConnectionRowState>) -> Boolean) =
    withTimeout(WAIT_MILLIS) {
      state.first { s ->
        val loaded = s.connections as? ConnectionsList.Loaded
        loaded != null && until(loaded.rows)
      }.let { (it.connections as ConnectionsList.Loaded).rows }
    }

  @Test
  fun connectionSettingsPageAndSetupApplyTheDefaultMarkRule() = LiveLibrary.use { library ->
    runBlocking {
      val defaultConnection = library.created("Default")
      library.koin.get<ConnectionRepository>().makeDefault(defaultConnection.id)
      val settings = library.viewModel<SettingsViewModel>()
      val connectionPage = library.viewModel<ConnectionViewModel>()
      val setup = library.viewModel<SetupViewModel> { parametersOf(SavedStateHandle()) }
      launch(Dispatchers.Main) { connectionPage.state.collect {} }
      connectionPage.show(ConnectionRoute.Saved(defaultConnection.id))

      val soleRow = settings.connectionRows { rows -> rows.any { it.connection.id == defaultConnection.id } }
        .single { it.connection.id == defaultConnection.id }
      assertTrue(soleRow.isDefault)
      assertFalse(soleRow.showDefaultMark)

      val solePage = withTimeout(WAIT_MILLIS) {
        connectionPage.state.filterIsInstance<ConnectionPageState.Shown>().first { it.isDefault }
      }
      assertFalse(solePage.showDefaultMark)

      val soleSetup = withTimeout(WAIT_MILLIS) {
        setup.state.filterIsInstance<SetupState.Shown>().first { it.library.connection != null }.library.connection!!
      }
      assertFalse(soleSetup.showDefaultMark)

      val work = library.created("Work")
      library.koin.get<ConnectionRepository>().makeDefault(work.id)
      val workRows = settings.connectionRows { rows ->
        rows.any { it.connection.id == work.id && it.isDefault }
      }
      assertTrue(workRows.single { it.connection.id == work.id }.showDefaultMark)
      assertFalse(workRows.single { it.connection.id == defaultConnection.id }.showDefaultMark)

      connectionPage.show(ConnectionRoute.Saved(work.id))
      val workPage = withTimeout(WAIT_MILLIS) {
        connectionPage.state.filterIsInstance<ConnectionPageState.Shown>()
          .first { it.saved?.id == work.id && it.isDefault }
      }
      assertTrue(workPage.showDefaultMark)

      val workSetup = withTimeout(WAIT_MILLIS) {
        setup.state.filterIsInstance<SetupState.Shown>()
          .first { it.library.connection?.name == "Work" }.library.connection!!
      }
      assertTrue(workSetup.showDefaultMark)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun summaryAndChatPickersApplyTheDefaultMarkRule() = LiveLibrary.use { library ->
    runBlocking {
      val defaultConnection = library.created("Default")
      library.koin.get<ConnectionRepository>().makeDefault(defaultConnection.id)
      val defaultPreset = library.defaultPreset()
      val summary = library.viewModel<SummarySettingsViewModel>()
      val choices = library.koin.get<ChatChoices>()

      val soleSummary = withTimeout(WAIT_MILLIS) {
        summary.state.filterIsInstance<SummarySettingsState.Shown>()
          .first { it.connections.any { item -> item.id == defaultConnection.id } }
          .connections.single { it.id == defaultConnection.id }
      }
      assertFalse(soleSummary.showDefaultMark)

      val soleChoices = withTimeout(WAIT_MILLIS) {
        choices.lists.first { list -> list.connections.any { it.id == defaultConnection.id } }
      }
      assertFalse(soleChoices.connections.single { it.id == defaultConnection.id }.showDefaultMark)
      assertFalse(soleChoices.presets.single { it.id == defaultPreset.id }.showDefaultMark)

      val workConnection = library.created("Work")
      library.koin.get<ConnectionRepository>().makeDefault(workConnection.id)
      val duplicatePresetId = Uuid.random()
      val presetRepository = library.koin.get<PresetRepository>()
      presetRepository.create(Preset(duplicatePresetId, "default", presetRepository.defaultContent()))

      val updatedSummary = withTimeout(WAIT_MILLIS) {
        summary.state.filterIsInstance<SummarySettingsState.Shown>()
          .first { it.connections.any { item -> item.id == workConnection.id && item.showDefaultMark } }.connections
      }
      assertTrue(updatedSummary.single { it.id == workConnection.id }.showDefaultMark)
      assertFalse(updatedSummary.single { it.id == defaultConnection.id }.showDefaultMark)

      val updatedChoices = withTimeout(WAIT_MILLIS) {
        choices.lists.first { list ->
          list.connections.any { it.id == workConnection.id && it.showDefaultMark } &&
            list.presets.any { it.id == duplicatePresetId }
        }
      }
      assertTrue(updatedChoices.connections.single { it.id == workConnection.id }.showDefaultMark)
      assertFalse(updatedChoices.connections.single { it.id == defaultConnection.id }.showDefaultMark)
      assertTrue(updatedChoices.presets.single { it.id == defaultPreset.id }.showDefaultMark)
      assertFalse(updatedChoices.presets.single { it.id == duplicatePresetId }.showDefaultMark)
      coroutineContext.cancelChildren()
    }
  }
}
