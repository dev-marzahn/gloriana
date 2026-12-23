package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.state.SaveFailure
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class PresetSessionsTest {
  private val sessions = PresetSessions()
  private val id = Uuid.random()
  private val edited = EditedPreset.Stored(id)
  private val stored = Preset(id, "Stored", PresetContent(emptyList(), WrapperPrompts.Defaults, ContinuePostfix.Space))

  private fun edit(text: String) =
    sessions.edit(edited, stored, PresetIntent.SetWrapper(WrapperPrompt.Impersonation, text))

  @Test
  fun closingThePageForgetsTheDraftAndItsNotes() {
    edit("Speak as the user.")
    sessions.importNotes(id, ImportNotes("preset.json", credentialsSkipped = true, samplersDroppedNoConnection = false))

    sessions.closed(edited)

    assertTrue(sessions.current(edited).holdsNothing)
  }

  @Test
  fun closingThePageWhileItSavesKeepsTheRunningSaveAndDropsItsNote() {
    edit("Speak as the user.")
    val saves = sessions.saves(edited)
    saves.start(ready = { _, _ -> true })
    saves.notSaved { it.copy(notSaved = SaveFailure.Other) }
    saves.start(ready = { _, _ -> true })

    sessions.closed(edited)

    val left = sessions.current(edited)
    val unsaved = assertNotNull(left.unsaved)
    assertTrue(unsaved.isSaving)
    assertEquals("Speak as the user.", unsaved.draft.content.wrappers[WrapperPrompt.Impersonation])
    assertNull(left.notSaved)
  }

  @Test
  fun aDiscardDuringASaveThatThenFailsKeepsWhatWasBeingSaved() {
    edit("Speak as the user.")
    val saves = sessions.saves(edited)
    saves.start(ready = { _, _ -> true })
    edit("Speak as someone else.")

    sessions.discard(edited)
    saves.notSaved()

    val unsaved = assertNotNull(sessions.current(edited).unsaved)
    assertEquals("Speak as the user.", unsaved.draft.content.wrappers[WrapperPrompt.Impersonation])
    assertTrue(unsaved.hasChanges)
  }

  @Test
  fun deletingAFilledInEntryLeavesTheDraftUnchanged() {
    val filled = PresetEntry(
      Uuid.random(),
      "charDescription",
      "Char Description",
      "",
      filledByApp = true,
      enabled = true,
      role = PromptRole.System,
      placement = EntryPlacement.Relative,
    )
    val editable = PresetEntry(
      Uuid.random(),
      "main",
      "Main Prompt",
      "Be vivid.",
      filledByApp = false,
      enabled = true,
      role = PromptRole.System,
      placement = EntryPlacement.Relative,
    )
    val preset = stored.copy(
      content = PresetContent(listOf(filled, editable), WrapperPrompts.Defaults, ContinuePostfix.Space),
    )

    sessions.edit(edited, preset, PresetIntent.DeleteEntry(filled.id))

    val unsaved = assertNotNull(sessions.current(edited).unsaved)
    assertEquals(preset, unsaved.draft)
    assertFalse(unsaved.hasChanges)
  }

  @Test
  fun finishingANewSaveAfterDiscardDoesNotReviveTheNewSessionOrCarryDiscardedEdits() = runTest {
    val newEdited = EditedPreset.New(Opening(id))
    val shown = sessions.openNew(newEdited) { stored }
    val written = assertNotNull(sessions.saves(newEdited).start(ready = { s, _ -> s.canSave(newEdited) }))
    sessions.edit(newEdited, stored, PresetIntent.SetWrapper(WrapperPrompt.Impersonation, "After save"))

    sessions.discard(newEdited)
    sessions.finishNewSave(newEdited, written)

    assertEquals(PresetSession(), sessions.current(newEdited))
    assertEquals(PresetSession(), shown.first())
    assertFalse(sessions.current(newEdited).saved)
    assertNull(sessions.current(EditedPreset.Stored(id)).unsaved)
  }

  @Test
  fun anUntouchedNewSessionHoldsNothingEvenBeforeSelectAllIsConsumed() = runTest {
    val newEdited = EditedPreset.New(Opening(id))
    val opened = sessions.openNew(newEdited) { stored }.first()

    assertEquals(opened, sessions.current(newEdited))
    assertEquals(NameFocusRequest.SelectAll, opened.nameFocus)
    assertNotNull(opened.unsaved)
    assertTrue(opened.holdsNothing)
  }

  @Test
  fun discardingAfterANoNameRefusalClearsTheErrorSoBlankingAgainShowsNoError() {
    sessions.edit(edited, stored, PresetIntent.SetName(""))
    sessions.saves(edited).startUnless(
      ready = { s, _ -> s.canSave(edited) },
      refusal = { preset -> PresetSaveRefusal.NoName.takeIf { preset.name.isBlank() } },
      refused = { s, _ -> s.withNoNameRefused() },
      started = { it.withSaveStarted() },
    )
    assertTrue(sessions.current(edited).nameMissing)

    sessions.discard(edited)
    assertTrue(sessions.current(edited).holdsNothing)
    assertFalse(sessions.current(edited).nameMissing)

    sessions.edit(edited, stored, PresetIntent.SetName(""))
    assertFalse(sessions.current(edited).nameMissing)
  }

  @Test
  fun closingAfterANoNameRefusalClearsTheErrorSoBlankingAgainShowsNoError() {
    sessions.edit(edited, stored, PresetIntent.SetName(""))
    sessions.saves(edited).startUnless(
      ready = { s, _ -> s.canSave(edited) },
      refusal = { preset -> PresetSaveRefusal.NoName.takeIf { preset.name.isBlank() } },
      refused = { s, _ -> s.withNoNameRefused() },
      started = { it.withSaveStarted() },
    )
    assertTrue(sessions.current(edited).nameMissing)

    sessions.closed(edited)
    assertTrue(sessions.current(edited).holdsNothing)
    assertFalse(sessions.current(edited).nameMissing)

    sessions.edit(edited, stored, PresetIntent.SetName(""))
    assertFalse(sessions.current(edited).nameMissing)
  }
}
