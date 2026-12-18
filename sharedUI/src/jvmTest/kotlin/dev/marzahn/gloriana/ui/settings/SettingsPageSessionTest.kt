package dev.marzahn.gloriana.ui.settings

import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.SaveStart
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.asCell
import dev.marzahn.gloriana.ui.state.update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private sealed interface SampleState {
  data object Loading : SampleState

  data object CouldNotLoad : SampleState

  data class Shown(
    override val unsaved: UnsavedCopy<String>,
    val error: String? = null,
    override val note: SaveFailure? = null,
  ) : SampleState, SettingsPageContent<String, Shown> {
    override val hasErrors: Boolean get() = error != null

    override fun withUnsaved(unsaved: UnsavedCopy<String>) = copy(unsaved = unsaved)

    override fun withNote(note: SaveFailure?) = copy(note = note)
  }
}

private data class SetValue(val value: String) : DraftEdit<String> {
  override fun applied(to: String) = value

  override fun replaces(earlier: DraftEdit<String>) = true
}

class SettingsPageSessionTest {
  private fun SettingsPageSession<String, SampleState.Shown>.withValue(stored: StoredValue<String>) = withStored(
    stored,
    initial = { SampleState.Shown(UnsavedCopy.of(it)) },
    updated = { shown, value -> shown.copy(unsaved = shown.unsaved.storedNow(value)) },
  )

  private fun SettingsPageSession<String, SampleState.Shown>.toState(): SampleState =
    state(SampleState.Loading, SampleState.CouldNotLoad) { it }

  @Test
  fun sessionHandlesConcurrentSavesAndReadFailuresAcrossRetry() {
    val session = MutableStateFlow<SettingsPageSession<String, SampleState.Shown>>(
      SettingsPageSession.Loading<String, SampleState.Shown>().withValue(StoredValue.Found("saved")),
    )
    val saves = settingsPageSaves(session.asCell())

    session.update { current ->
      current.withPage { it.copy(unsaved = it.unsaved.edited(SetValue("edited"))) }
    }
    val started = assertIs<SaveStart.Started<String>>(
      saves.startSettingsSave(
        refusal = { it.takeIf(String::isBlank) },
        refused = { page, error -> page.copy(error = error) },
      ),
    )
    assertNull(
      saves.startSettingsSave(
        refusal = { it.takeIf(String::isBlank) },
        refused = { page, error -> page.copy(error = error) },
      ),
    )

    session.update { it.withValue(StoredValue.CouldNotLoad) }
    assertEquals(SampleState.CouldNotLoad, session.value.toState())
    saves.notSaved { it.withNote(SaveFailure.Storage) }
    session.update { it.withValue(StoredValue.Loading) }
    assertEquals(SampleState.Loading, session.value.toState())
    session.update { it.withValue(StoredValue.Found("saved")) }

    val shown = assertIs<SampleState.Shown>(session.value.toState())
    assertFalse(shown.unsaved.isSaving)
    assertEquals(SaveFailure.Storage, shown.note)
    assertEquals(started.draft, shown.unsaved.draft)
  }

  @Test
  fun sessionsHoldInFlightSaveAcrossCloseAndReopenAndDropCleanState() = runBlocking {
    val sessions = SettingsPageSessions<String, SampleState.Shown>()
    val first = sessions.pageOpened()
    val saves = settingsPageSaves(first.session)
    first.session.update { it.withValue(StoredValue.Found("saved")) }
    first.session.update { current ->
      current.withPage { it.copy(unsaved = it.unsaved.edited(SetValue("edited"))) }
    }
    assertIs<SaveStart.Started<String>>(
      saves.startSettingsSave(
        refusal = { null },
        refused = { page, _: String -> page },
      ),
    )

    first.close()

    val second = sessions.pageOpened()
    val kept = assertIs<SampleState.Shown>(second.session.values.first().toState())
    assertTrue(kept.unsaved.isSaving)
    assertEquals("edited", kept.unsaved.draft)

    saves.saved("edited")
    second.close()

    val third = sessions.pageOpened()
    assertEquals(SampleState.Loading, third.session.values.first().toState())
    third.close()
  }
}
