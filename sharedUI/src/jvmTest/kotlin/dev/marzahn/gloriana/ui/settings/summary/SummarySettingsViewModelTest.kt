package dev.marzahn.gloriana.ui.settings.summary

import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.summary.SummaryConnection
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsSave
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.SaveStart
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.asCell
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.text.grouped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class SummarySettingsViewModelTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private suspend fun SummarySettingsViewModel.shownWhen(holds: (SummarySettingsState.Shown) -> Boolean) =
    withTimeout(WAIT_MILLIS) { state.first { it is SummarySettingsState.Shown && holds(it) } }
      .let { assertIs<SummarySettingsState.Shown>(it) }

  private suspend fun SummarySettingsViewModel.savedAs(settings: SummarySettings) = shownWhen {
    !it.unsaved.isSaving && !it.unsaved.hasChanges && it.unsaved.draft == SummarySettingsDraft.of(settings)
  }

  @Test
  fun defaultsLoadWithCurrentChatAndDisableUseDefaultsAndSave() = LiveLibrary.use { library ->
    runBlocking {
      val page = library.koin.get<SummarySettingsViewModel>()
      val shown = page.shownWhen { true }

      assertEquals(SummaryConnection.CurrentChat, shown.unsaved.draft.connection)
      assertEquals(SummarySettings.DEFAULT_SUMMARY_PROMPT, shown.unsaved.draft.prompt)
      assertEquals("30", shown.unsaved.draft.verbatimMessages)
      assertEquals("", shown.unsaved.draft.verbatimTokens)
      assertEquals("3", shown.unsaved.draft.snippetMessages)
      assertEquals("5", shown.unsaved.draft.layerSize)
      assertEquals("3", shown.unsaved.draft.promoted)
      assertEquals("3", shown.unsaved.draft.layers)
      assertFalse(shown.canSave)
      assertFalse(shown.canUseDefaults)
      assertEquals(SummaryPreview(30, 33, listOf(3L, 9L, 27L)), shown.unsaved.draft.preview())
    }
  }

  @Test
  fun everySettingSavesReadsBackAndResetsWithUseDefaults() = LiveLibrary.use { library ->
    runBlocking {
      val connection = library.created("Summariser")
      val page = library.koin.get<SummarySettingsViewModel>()
      page.shownWhen { it.connections.any { item -> item.id == connection.id } }

      page.pickConnection(SummaryConnection.Chosen(connection.id))
      page.editText(SummaryField.Text.Prompt, "Custom summary prompt for {{char}}.")
      page.editText(SummaryField.Text.VerbatimMessages, "20")
      page.editText(SummaryField.Text.VerbatimTokens, "4000")
      page.editText(SummaryField.Text.SnippetMessages, "4")
      page.editText(SummaryField.Text.LayerSize, "8")
      page.editText(SummaryField.Text.Promoted, "4")
      page.editText(SummaryField.Text.Layers, "4")
      page.save()

      val expected = SummarySettings(
        verbatimMessages = 20,
        verbatimTokens = 4_000,
        snippetMessages = 4,
        layerSize = 8,
        promoted = 4,
        layers = 4,
        summaryPrompt = "Custom summary prompt for {{char}}.",
        summaryConnection = SummaryConnection.Chosen(connection.id),
      )
      val saved = page.savedAs(expected)
      assertEquals(expected, library.koin.get<SummarySettingsStore>().current())
      assertTrue(saved.canUseDefaults)
      assertEquals(SummaryPreview(20, 24, listOf(4L, 16L, 64L, 256L)), saved.unsaved.draft.preview())

      page.useDefaults()
      val resetDraft = page.shownWhen { it.unsaved.hasChanges }
      assertFalse(resetDraft.canUseDefaults)
      assertTrue(resetDraft.canSave)

      page.save()
      val restored = page.savedAs(SummarySettings())
      assertEquals(SummarySettings(), library.koin.get<SummarySettingsStore>().current())
      assertFalse(restored.canUseDefaults)
    }
  }

  @Test
  fun outOfRangeValuesAndBlankPromptAreRefusedWithoutChangingStoredValues() = LiveLibrary.use { library ->
    runBlocking {
      val page = library.koin.get<SummarySettingsViewModel>()
      page.shownWhen { true }

      page.editText(SummaryField.Text.Prompt, "   ")
      page.editText(SummaryField.Text.VerbatimMessages, "1")
      page.editText(SummaryField.Text.VerbatimTokens, "499")
      page.editText(SummaryField.Text.SnippetMessages, "51")
      page.editText(SummaryField.Text.LayerSize, "51")
      page.editText(SummaryField.Text.Promoted, "1")
      page.editText(SummaryField.Text.Layers, "11")
      page.save()

      val refused = page.shownWhen { it.errors.isNotEmpty() }
      assertEquals(SummaryFieldError.BlankPrompt, refused.errors[SummaryField.Text.Prompt])
      assertEquals(SummaryFieldError.WholeNumberRange(2, 1_000), refused.errors[SummaryField.Text.VerbatimMessages])
      assertEquals(SummaryFieldError.WholeNumberRange(500, 1_000_000), refused.errors[SummaryField.Text.VerbatimTokens])
      assertEquals(SummaryFieldError.WholeNumberRange(1, 50), refused.errors[SummaryField.Text.SnippetMessages])
      assertEquals(SummaryFieldError.WholeNumberRange(2, 50), refused.errors[SummaryField.Text.LayerSize])
      assertEquals(SummaryFieldError.WholeNumberRange(2, 50), refused.errors[SummaryField.Text.Promoted])
      assertEquals(SummaryFieldError.WholeNumberRange(1, 10), refused.errors[SummaryField.Text.Layers])
      assertNull(refused.unsaved.draft.preview())
      assertEquals(SummaryField.Text.Prompt, page.focusRequests.first())
      assertEquals(SummarySettings(), library.koin.get<SummarySettingsStore>().current())
    }
  }

  @Test
  fun promotedGreaterThanLayerSizeIsRefusedWithLayerSizeLimit() = LiveLibrary.use { library ->
    runBlocking {
      val page = library.koin.get<SummarySettingsViewModel>()
      page.shownWhen { true }

      page.editText(SummaryField.Text.LayerSize, "4")
      page.editText(SummaryField.Text.Promoted, "5")
      page.save()

      val refused = page.shownWhen { SummaryField.Text.Promoted in it.errors }
      assertEquals(SummaryFieldError.PromotedRange(4), refused.errors[SummaryField.Text.Promoted])
      assertEquals(SummaryField.Text.Promoted, page.focusRequests.first())
      assertNull(refused.unsaved.draft.preview())

      page.editText(SummaryField.Text.LayerSize, "6")
      val cleared = page.shownWhen { SummaryField.Text.Promoted !in it.errors }
      assertEquals(SummaryPreview(30, 33, listOf(3L, 15L, 75L)), cleared.unsaved.draft.preview())
    }
  }

  @Test
  fun savingADeletedChosenConnectionReportsConnectionMissingAndSurvivesTextEdits() = LiveLibrary.use { library ->
    runBlocking {
      val connection = library.created("Temp")
      val page = library.koin.get<SummarySettingsViewModel>()
      page.shownWhen { it.connections.any { item -> item.id == connection.id } }

      page.pickConnection(SummaryConnection.Chosen(connection.id))
      library.koin.get<ConnectionRepository>().delete(connection.id)
      page.shownWhen { it.connections.none { item -> item.id == connection.id } }

      page.save()

      val refused = page.shownWhen { SummaryField.Connection in it.errors }
      assertEquals(SummaryFieldError.ConnectionMissing, refused.errors[SummaryField.Connection])
      assertEquals(SummaryField.Connection, page.focusRequests.first())

      page.editText(SummaryField.Text.VerbatimMessages, "25")
      val afterEdit = page.shownWhen { it.unsaved.draft.verbatimMessages == "25" }
      assertEquals(SummaryFieldError.ConnectionMissing, afterEdit.errors[SummaryField.Connection])
    }
  }

  @Test
  fun anOpenPageFollowsAWriteFromElsewhereUnderItsEdits() = LiveLibrary.use { library ->
    runBlocking {
      val page = library.koin.get<SummarySettingsViewModel>()
      page.shownWhen { true }
      page.editText(SummaryField.Text.Layers, "5")

      assertEquals(
        SummarySettingsSave.Saved,
        library.koin.get<SummarySettingsStore>().save(SummarySettings(verbatimMessages = 40)),
      )

      val followed = page.shownWhen { it.unsaved.stored.verbatimMessages == "40" }
      assertEquals("40", followed.unsaved.draft.verbatimMessages)
      assertEquals("5", followed.unsaved.draft.layers)
      assertTrue(followed.unsaved.hasChanges)
    }
  }

  @Test
  fun aDiscardDuringASaveThatThenFailsKeepsWhatWasBeingSaved() = LiveLibrary.use { library ->
    runBlocking {
      val page = library.koin.get<SummarySettingsViewModel>()
      page.shownWhen { true }
      page.editText(SummaryField.Text.VerbatimMessages, "25")
      library.refuseChangesTo("library_settings")
      library.writes.hold()
      page.save()
      page.shownWhen { it.unsaved.isSaving }
      library.writes.awaitCaught()
      page.editText(SummaryField.Text.Layers, "4")
      page.shownWhen { it.unsaved.isSaving && it.unsaved.draft.layers == "4" }

      page.discard()
      page.shownWhen { it.unsaved.isSaving && it.unsaved.draft.layers == "3" }
      library.writes.release()

      val failed = page.shownWhen { !it.unsaved.isSaving && it.note == SaveFailure.Other }
      assertEquals("25", failed.unsaved.draft.verbatimMessages)
      assertEquals("3", failed.unsaved.draft.layers)
      assertTrue(failed.unsaved.hasChanges)
    }
  }

  @Test
  fun sessionHandlesConcurrentSavesAndReadFailuresAcrossRetry() {
    val initial = SummarySettingsRead(SummarySettings(verbatimMessages = 20), emptyList())
    val session = MutableStateFlow<SummarySettingsSession>(
      SummarySettingsSession.Loading().withStored(StoredValue.Found(initial)),
    )
    val saves = summarySettingsSaves(session.asCell())

    session.update { current ->
      current.withPage {
        it.copy(unsaved = it.unsaved.edited(SummaryEdit.SetText(SummaryField.Text.VerbatimMessages, "25")))
      }
    }
    val started = assertIs<SaveStart.Started<SummarySettingsDraft>>(saves.startSave())
    assertNull(saves.startSave())

    session.update { it.withStored(StoredValue.CouldNotLoad) }
    saves.notSaved { it.withNote(SaveFailure.Storage) }
    session.update { it.withStored(StoredValue.Loading) }
    session.update { it.withStored(StoredValue.Found(initial)) }

    val shown = assertIs<SummarySettingsState.Shown>(session.value.state)
    assertFalse(shown.unsaved.isSaving)
    assertEquals(SaveFailure.Storage, shown.note)
    assertEquals(started.draft.verbatimMessages, shown.unsaved.draft.verbatimMessages)
  }

  @Test
  fun nonAsciiDigitsAreRefusedByNumberRule() = LiveLibrary.use { library ->
    runBlocking {
      val page = library.koin.get<SummarySettingsViewModel>()
      page.shownWhen { true }

      page.editText(SummaryField.Text.VerbatimMessages, "٣٠")
      page.save()

      val refused = page.shownWhen { SummaryField.Text.VerbatimMessages in it.errors }
      assertEquals(SummaryFieldError.WholeNumberRange(2, 1_000), refused.errors[SummaryField.Text.VerbatimMessages])
    }
  }

  @Test
  fun groupedLongUsesLocaleGrouping() {
    val value = 1_000_000_000L
    assertEquals(String.format(Locale.getDefault(), "%,d", value), grouped(value))
  }
}
