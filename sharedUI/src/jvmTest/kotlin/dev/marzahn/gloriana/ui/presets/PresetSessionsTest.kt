package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.ui.state.SaveFailure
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
  private val stored = PresetContent(emptyList(), WrapperPrompts.Defaults, ContinuePostfix.Space)

  private fun edit(text: String) = sessions.edit(id, stored, PresetIntent.SetWrapper(WrapperPrompt.Impersonation, text))

  @Test
  fun closingThePageForgetsTheDraftAndItsNotes() {
    edit("Speak as the user.")
    sessions.importNotes(id, ImportNotes("preset.json", credentialsSkipped = true, samplersDroppedNoConnection = false))

    sessions.closed(id)

    assertTrue(sessions.current(id).holdsNothing)
  }

  @Test
  fun closingThePageWhileItSavesKeepsTheRunningSaveAndDropsItsNote() {
    edit("Speak as the user.")
    val saves = sessions.saves(id)
    saves.start(ready = { _, _ -> true })
    saves.notSaved { it.copy(notSaved = SaveFailure.Other) }
    saves.start(ready = { _, _ -> true })

    sessions.closed(id)

    val left = sessions.current(id)
    val unsaved = assertNotNull(left.unsaved)
    assertTrue(unsaved.isSaving)
    assertEquals("Speak as the user.", unsaved.draft.wrappers[WrapperPrompt.Impersonation])
    assertNull(left.notSaved)
  }

  @Test
  fun aDiscardDuringASaveThatThenFailsKeepsWhatWasBeingSaved() {
    edit("Speak as the user.")
    val saves = sessions.saves(id)
    saves.start(ready = { _, _ -> true })
    edit("Speak as someone else.")

    sessions.discard(id)
    saves.notSaved()

    val unsaved = assertNotNull(sessions.current(id).unsaved)
    assertEquals("Speak as the user.", unsaved.draft.wrappers[WrapperPrompt.Impersonation])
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
      role = EntryRole.System,
      placement = EntryPlacement.Relative,
    )
    val editable = PresetEntry(
      Uuid.random(),
      "main",
      "Main Prompt",
      "Be vivid.",
      filledByApp = false,
      enabled = true,
      role = EntryRole.System,
      placement = EntryPlacement.Relative,
    )
    val content = PresetContent(listOf(filled, editable), WrapperPrompts.Defaults, ContinuePostfix.Space)

    sessions.edit(id, content, PresetIntent.DeleteEntry(filled.id))

    val unsaved = assertNotNull(sessions.current(id).unsaved)
    assertEquals(content, unsaved.draft)
    assertFalse(unsaved.hasChanges)
  }
}
