package dev.marzahn.gloriana.ui.settings.writing

import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.writing.WritingSettings
import dev.marzahn.gloriana.logic.writing.WritingSettingsProblem
import dev.marzahn.gloriana.logic.writing.WritingSettingsSave
import dev.marzahn.gloriana.logic.writing.WritingSettingsStore
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class WritingSettingsViewModelTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private suspend fun WritingSettingsViewModel.shownWhen(holds: (WritingSettingsState.Shown) -> Boolean) =
    withTimeout(WAIT_MILLIS) { state.first { it is WritingSettingsState.Shown && holds(it) } }
      .let { assertIs<WritingSettingsState.Shown>(it) }

  private suspend fun WritingSettingsViewModel.savedAs(settings: WritingSettings) = shownWhen {
    !it.unsaved.isSaving && !it.unsaved.hasChanges && it.unsaved.draft == settings
  }

  @Test
  fun defaultsLoadWithCurrentChatAndDisableUseDefaultsAndSave() = LiveLibrary.use { library ->
    runBlocking {
      val page = library.viewModel<WritingSettingsViewModel>()
      val shown = page.shownWhen { true }

      assertEquals(ConnectionPick.CurrentChat, shown.unsaved.draft.connection)
      assertEquals(WritingSettings.DEFAULT_PROMPT, shown.unsaved.draft.prompt)
      assertFalse(shown.canSave)
      assertFalse(shown.canUseDefaults)
    }
  }

  @Test
  fun connectionAndPromptSaveReadBackAndResetWithUseDefaults() = LiveLibrary.use { library ->
    runBlocking {
      val connection = library.created("Editor")
      val page = library.viewModel<WritingSettingsViewModel>()
      page.shownWhen { it.connections.any { item -> item.id == connection.id } }

      page.pickConnection(ConnectionPick.Chosen(connection.id))
      page.editPrompt("Tighten prose and fix typos.")
      page.save()

      val expected = WritingSettings(
        prompt = "Tighten prose and fix typos.",
        connection = ConnectionPick.Chosen(connection.id),
      )
      val saved = page.savedAs(expected)
      assertEquals(expected, library.koin.get<WritingSettingsStore>().current())
      assertTrue(saved.canUseDefaults)

      page.useDefaults()
      val resetDraft = page.shownWhen { it.unsaved.hasChanges }
      assertEquals(WritingSettings(), resetDraft.unsaved.draft)
      assertFalse(resetDraft.canUseDefaults)
      assertTrue(resetDraft.canSave)

      page.save()
      val restored = page.savedAs(WritingSettings())
      assertEquals(WritingSettings(), library.koin.get<WritingSettingsStore>().current())
      assertFalse(restored.canUseDefaults)
    }
  }

  @Test
  fun blankPromptIsRefusedWithoutChangingStoredValues() = LiveLibrary.use { library ->
    runBlocking {
      val page = library.viewModel<WritingSettingsViewModel>()
      page.shownWhen { true }

      page.editPrompt("   ")
      page.save()

      val refused = page.shownWhen { it.errors.isNotEmpty() }
      assertEquals(setOf(WritingSettingsProblem.Prompt), refused.errors)
      assertEquals(WritingSettingsProblem.Prompt, page.focusRequests.first())
      assertEquals(WritingSettings(), library.koin.get<WritingSettingsStore>().current())
    }
  }

  @Test
  fun savingADeletedChosenConnectionReportsConnectionMissingAndSurvivesPromptEdits() = LiveLibrary.use { library ->
    runBlocking {
      val connection = library.created("Temp")
      val page = library.viewModel<WritingSettingsViewModel>()
      page.shownWhen { it.connections.any { item -> item.id == connection.id } }

      page.pickConnection(ConnectionPick.Chosen(connection.id))
      library.koin.get<ConnectionRepository>().delete(connection.id)
      page.shownWhen { it.connections.none { item -> item.id == connection.id } }

      page.save()

      val refused = page.shownWhen { WritingSettingsProblem.ConnectionMissing in it.errors }
      assertEquals(setOf(WritingSettingsProblem.ConnectionMissing), refused.errors)
      assertEquals(WritingSettingsProblem.ConnectionMissing, page.focusRequests.first())

      page.editPrompt("Edited prompt.")
      val afterEdit = page.shownWhen { it.unsaved.draft.prompt == "Edited prompt." }
      assertTrue(WritingSettingsProblem.ConnectionMissing in afterEdit.errors)
    }
  }

  @Test
  fun deletingTheSavedConnectionMovesTheOpenPageToItsFallback() = LiveLibrary.use { library ->
    runBlocking {
      val fallback = library.created("Default")
      val chosen = library.created("Chosen")
      assertEquals(
        WritingSettingsSave.Saved,
        library.koin.get<WritingSettingsStore>().save(WritingSettings(connection = ConnectionPick.Chosen(chosen.id))),
      )
      val page = library.viewModel<WritingSettingsViewModel>()
      page.shownWhen { it.unsaved.draft.connection == ConnectionPick.Chosen(chosen.id) }

      library.koin.get<ConnectionRepository>().delete(chosen.id)

      val moved = page.shownWhen { it.unsaved.draft.connection == ConnectionPick.Chosen(fallback.id) }
      assertFalse(moved.unsaved.hasChanges)
    }
  }
}
