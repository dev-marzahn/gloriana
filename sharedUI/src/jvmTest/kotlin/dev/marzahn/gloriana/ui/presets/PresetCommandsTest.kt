package dev.marzahn.gloriana.ui.presets

import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetImport
import dev.marzahn.gloriana.logic.presets.PresetImportResult
import dev.marzahn.gloriana.logic.presets.PresetLookup
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import kotlin.io.path.deleteIfExists
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

private const val PRESET =
  """{"prompts": [
    {"identifier": "main", "name": "Main Prompt", "role": "system", "content": "Be vivid."},
    {"identifier": "nsfw", "name": "Auxiliary Prompt", "role": "system", "content": "Stay in character.",
     "injection_position": 1, "injection_depth": 4}
  ],
  "prompt_order": [{"character_id": 100001, "order": [
    {"identifier": "main", "enabled": true},
    {"identifier": "nsfw", "enabled": true}
  ]}]}"""

class PresetCommandsTest {
  private class Fixture(val library: LiveLibrary) {
    val sessions: PresetSessions = library.koin.get()
    val commands: PresetCommands = library.koin.get()
    val repository: PresetRepository = library.koin.get()
    val lookup: PresetLookup = library.koin.get()

    val stored: Preset = runBlocking {
      val file = Files.createTempFile("gloriana-preset", ".json").apply { writeText(PRESET) }
      val result = library.koin.get<PresetImport>().import(DesktopPickedFile(file))
      file.deleteIfExists()
      read(assertIs<PresetImportResult.Imported>(result).id)
    }

    val id: Uuid get() = stored.id

    val edited: EditedPreset.Stored get() = EditedPreset.Stored(id)

    val route: PresetRoute get() = PresetRoute(id)

    fun read(id: Uuid = stored.id): Preset = runBlocking {
      assertIs<StoredPreset.Readable>(repository.preset(id).first()).preset
    }

    fun defaultId(): Uuid = runBlocking {
      withTimeout(WAIT_MILLIS) { checkNotNull(lookup.default().first { it != null }) }
    }

    fun awaitConfirming(): ItemActivity.ConfirmingDelete = runBlocking {
      withTimeout(WAIT_MILLIS) {
        sessions.session(edited).first { it.work.activity is ItemActivity.ConfirmingDelete }.work.activity
          as ItemActivity.ConfirmingDelete
      }
    }

    fun draft(): Preset? = sessions.current(edited).unsaved?.draft

    fun turnOff(entry: Int, pageShows: Preset = stored) =
      sessions.edit(edited, pageShows, PresetIntent.SetOn(stored.content.entries[entry].id, on = false))

    fun awaitIdle() = runBlocking {
      withTimeout(WAIT_MILLIS) { sessions.session(edited).first { it.isIdle } }
    }

    fun awaitStoreHolds(preset: Preset) = runBlocking {
      withTimeout(WAIT_MILLIS) {
        repository.preset(id).first { (it as? StoredPreset.Readable)?.preset == preset }
      }
    }
  }

  private fun withPreset(block: Fixture.() -> Unit) = LiveLibrary.use { Fixture(it).block() }

  @Test
  fun aDeleteTheStoreRefusesKeepsThePresetAndShowsTheNote() = withPreset {
    runBlocking {
      library.koin.get<GlorianaDatabase>().useWriterConnection {
        it.execSQL("CREATE TRIGGER refuse_delete BEFORE DELETE ON presets BEGIN SELECT RAISE(ABORT, 'refused'); END")
      }
    }
    commands.onStored.deletes.askToDelete(id)
    awaitConfirming()

    commands.onStored.deletes.confirmDelete(id, stored.name)
    awaitIdle()

    assertEquals(NotDeleted.Failed, sessions.current(edited).work.notDeleted)
    assertEquals(stored, read())
  }

  @Test
  fun theDeleteQuestionNamesTheDefaultTheChatsMoveTo() = withPreset {
    library.chatsUsing[ChatSetting.Preset to id] = 3
    commands.onStored.deletes.askToDelete(id)

    val confirming = awaitConfirming()

    assertEquals(DeleteImpact.MovesChats(chats = 3, to = read(defaultId()).name), confirming.impact)
  }

  @Test
  fun theDefaultPresetIsAskedAboutAsLeavingItsChatsWithNoOtherDefault() = withPreset {
    runBlocking { repository.makeDefault(id) }
    library.chatsUsing[ChatSetting.Preset to id] = 3
    commands.onStored.deletes.askToDelete(id)

    assertEquals(DeleteImpact.LeavesChats(chats = 3), awaitConfirming().impact)
  }

  @Test
  fun aPresetNoChatUsesIsAskedAboutWithoutNamingTheDefault() = withPreset {
    commands.onStored.deletes.askToDelete(id)

    assertEquals(DeleteImpact.NoChats, awaitConfirming().impact)
  }

  @Test
  fun aDefaultNameThatCannotBeReadAsksWithoutTheCountAndSaysNothingFailed() = withPreset {
    library.chatsUsing[ChatSetting.Preset to id] = 3
    library.makeUnreadable("library_settings")
    commands.onStored.deletes.askToDelete(id)

    assertEquals(DeleteImpact.Unknown, awaitConfirming().impact)
    assertNull(sessions.current(edited).work.notDeleted)
  }

  @Test
  fun aPresetMadeTheDefaultBeforeItsDeleteIsRefusedAsTheDefaultWithoutRetry() = withPreset {
    commands.onStored.deletes.askToDelete(id)
    awaitConfirming()
    runBlocking { repository.makeDefault(id) }

    commands.onStored.deletes.confirmDelete(id, stored.name)
    awaitIdle()

    assertEquals(NotDeleted.IsDefault, sessions.current(edited).work.notDeleted)
    assertEquals(stored, read())
  }

  @Test
  fun makeDefaultMovesTheDefaultToThePreset() = withPreset {
    commands.onStored.makeDefault(id, stored.name)

    runBlocking { withTimeout(WAIT_MILLIS) { lookup.default().first { it == id } } }
    assertFalse(sessions.current(edited).work.notMadeDefault)
  }

  @Test
  fun anEditOnAPageWhoseStoredValueLagsKeepsTheSavedChange() = withPreset {
    turnOff(0)
    val saved = checkNotNull(draft())
    commands.save(edited)
    awaitIdle()
    awaitStoreHolds(saved)

    turnOff(1)

    assertEquals(listOf(false, false), draft()?.content?.entries?.map { it.enabled })
  }

  @Test
  fun theStoredValueTakesOverFromTheSavedBaselineOnceItArrives() = withPreset {
    turnOff(0)
    val saved = checkNotNull(draft())
    commands.save(edited)
    awaitIdle()
    awaitStoreHolds(saved)

    sessions.storedNow(id, saved)
    assertEquals(PresetSession(), sessions.current(edited))
    turnOff(1, pageShows = saved)

    val unsaved = checkNotNull(sessions.current(edited).unsaved)
    assertEquals(saved, unsaved.baseline)
    assertEquals(listOf(false, false), unsaved.draft.content.entries.map { it.enabled })
  }

  @Test
  fun aStoredValueThatDiffersFromTheSaveStillEndsTheSavedBaseline() = withPreset {
    turnOff(0)
    val saved = checkNotNull(draft())
    commands.save(edited)
    awaitIdle()
    awaitStoreHolds(saved)

    val normalised = saved.copy(
      content = saved.content.copy(wrappers = saved.content.wrappers.with(WrapperPrompt.NewChat, "Changed in storage")),
    )
    sessions.storedNow(id, normalised)

    val page = PresetPageState.Shown.Stored(
      route,
      normalised,
      sessions.current(edited),
      export = null,
      isDefault = false,
      showDefaultMark = false,
    )
    assertEquals(normalised, page.unsaved.baseline)
    assertFalse(page.hasChanges)
  }

  @Test
  fun aSavedDraftIsStoredAsWrittenSoTheSavedBaselineEnds() = withPreset {
    sessions.edit(edited, stored, PresetIntent.SetWrapper(WrapperPrompt.NewChat, "  Padded wrapper  "))
    turnOff(0)
    val saved = checkNotNull(draft())

    commands.save(edited)
    awaitIdle()
    awaitStoreHolds(saved)
    sessions.storedNow(id, read())

    assertEquals(saved, read())
    assertEquals(PresetSession(), sessions.current(edited))
  }

  @Test
  fun aPageStatePairingTheNewSessionWithTheOlderReadKeepsTheSavedChange() = withPreset {
    turnOff(0)
    val saved = checkNotNull(draft())
    commands.save(edited)
    awaitIdle()
    awaitStoreHolds(saved)
    turnOff(1, pageShows = saved)
    sessions.storedNow(id, saved)

    val page = PresetPageState.Shown.Stored(
      route,
      stored,
      sessions.current(edited),
      export = null,
      isDefault = false,
      showDefaultMark = false,
    )

    assertEquals(listOf(false, false), page.content.entries.map { it.enabled })
  }

  @Test
  fun thePagesStateFollowsTheStoredValueAfterASave() = withPreset {
    turnOff(0)
    val saved = checkNotNull(draft())
    commands.save(edited)
    awaitIdle()
    awaitStoreHolds(saved)
    val page: PresetViewModel = library.viewModel()

    val shown = runBlocking(Dispatchers.Main) {
      page.show(route)
      withTimeout(WAIT_MILLIS) { page.state.first { (it as? PresetPageState.Shown)?.unsaved?.stored == saved } }
    }

    assertFalse(assertIs<PresetPageState.Shown>(shown).hasChanges)
  }

  @Test
  fun anEditDuringSavingStaysAsTheDraftAfterTheSave() = withPreset {
    turnOff(0)
    val saved = checkNotNull(draft())
    commands.save(edited)
    turnOff(1)

    awaitIdle()
    awaitStoreHolds(saved)

    assertEquals(listOf(false, true), read().content.entries.map { it.enabled })
    assertEquals(listOf(false, false), draft()?.content?.entries?.map { it.enabled })
  }

  @Test
  fun aRefusedSaveKeepsTheDraftAndShowsTheNote() = withPreset {
    val inChat = stored.content.entries.first { it.placement is EntryPlacement.InChat }
    sessions.edit(edited, stored, PresetIntent.SetPlacement(inChat.id, EntryPlacement.InChat(-1)))
    val draft = draft()

    commands.save(edited)
    awaitIdle()

    assertEquals(SaveFailure.Other, sessions.current(edited).notSaved)
    assertEquals(draft, draft())
    assertEquals(stored.content, read().content)
  }

  @Test
  fun anEditFromAPageShowingAnOlderRowKeepsTheNewerRowUnderTheEdits() = withPreset {
    turnOff(0)
    val newer = stored.copy(
      content = stored.content.copy(wrappers = stored.content.wrappers.with(WrapperPrompt.NewChat, "From storage")),
    )
    sessions.storedNow(id, newer)

    turnOff(1, pageShows = stored)

    val unsaved = checkNotNull(sessions.current(edited).unsaved)
    assertEquals(newer, unsaved.baseline)
    assertEquals("From storage", unsaved.draft.content.wrappers[WrapperPrompt.NewChat])
    assertEquals(listOf(false, false), unsaved.draft.content.entries.map { it.enabled })
  }

  @Test
  fun anEditDuringNewPresetSaveIsCarriedOverToTheStoredSession() = withPreset {
    val newId = Uuid.random()
    val newEdited = EditedPreset.New(Opening(newId))
    sessions.openNew(newEdited) { Preset(newId, "New Preset", repository.defaultContent()) }
    val initial = checkNotNull(sessions.current(newEdited).unsaved).draft
    val firstEntry = initial.content.entries.first()
    val toggled = !firstEntry.enabled

    commands.save(newEdited)
    sessions.edit(newEdited, initial, PresetIntent.SetOn(firstEntry.id, toggled))
    runBlocking { withTimeout(WAIT_MILLIS) { sessions.session(newEdited).first { it.saved } } }

    assertNull(sessions.current(newEdited).unsaved)
    assertEquals(firstEntry.enabled, read(newId).content.entries.first().enabled)
    val carried = checkNotNull(sessions.current(EditedPreset.Stored(newId)).unsaved)
    assertEquals(toggled, carried.draft.content.entries.first().enabled)
  }

  @Test
  fun anEditLandingOnNewPresetRightAfterSaveFinishesMovesToTheStoredSession() = withPreset {
    val newId = Uuid.random()
    val newEdited = EditedPreset.New(Opening(newId))
    sessions.openNew(newEdited) { Preset(newId, "New Preset", repository.defaultContent()) }
    val initial = checkNotNull(sessions.current(newEdited).unsaved).draft
    val firstEntry = initial.content.entries.first()
    val toggled = !firstEntry.enabled

    commands.save(newEdited)
    runBlocking { withTimeout(WAIT_MILLIS) { sessions.session(newEdited).first { it.saved } } }

    sessions.edit(newEdited, initial, PresetIntent.SetOn(firstEntry.id, toggled))

    assertNull(sessions.current(newEdited).unsaved)
    val storedUnsaved = checkNotNull(sessions.current(EditedPreset.Stored(newId)).unsaved)
    assertEquals(toggled, storedUnsaved.draft.content.entries.first().enabled)
  }

  @Test
  fun anEditBeforeNewPresetSaveSurvivesAnEditLandingRightAfterSaveFinishes() = withPreset {
    val newId = Uuid.random()
    val newEdited = EditedPreset.New(Opening(newId))
    sessions.openNew(newEdited) { Preset(newId, "New Preset", repository.defaultContent()) }
    val initial = checkNotNull(sessions.current(newEdited).unsaved).draft
    val firstPrompt = WrapperPrompt.entries[0]
    val secondPrompt = WrapperPrompt.entries[1]

    sessions.edit(newEdited, initial, PresetIntent.SetWrapper(firstPrompt, "before-save"))
    commands.save(newEdited)
    runBlocking { withTimeout(WAIT_MILLIS) { sessions.session(newEdited).first { it.saved } } }

    sessions.edit(newEdited, initial, PresetIntent.SetWrapper(secondPrompt, "after-save"))

    assertNull(sessions.current(newEdited).unsaved)
    val storedUnsaved = checkNotNull(sessions.current(EditedPreset.Stored(newId)).unsaved)
    assertEquals("before-save", storedUnsaved.draft.content.wrappers[firstPrompt])
    assertEquals("after-save", storedUnsaved.draft.content.wrappers[secondPrompt])
  }

  @Test
  fun concurrentEditsRacingWithNewPresetSaveCompletionAreNeverLost() = withPreset {
    repeat(10) {
      val newId = Uuid.random()
      val newEdited = EditedPreset.New(Opening(newId))
      sessions.openNew(newEdited) { Preset(newId, "New Preset", repository.defaultContent()) }
      val initial = checkNotNull(sessions.current(newEdited).unsaved).draft
      val prompts = WrapperPrompt.entries

      runBlocking {
        val writer = launch(Dispatchers.Default) {
          prompts.forEachIndexed { index, prompt ->
            sessions.edit(newEdited, initial, PresetIntent.SetWrapper(prompt, "edit-$index"))
          }
        }
        commands.save(newEdited)
        withTimeout(WAIT_MILLIS) { sessions.session(newEdited).first { it.saved } }
        writer.join()
      }

      assertNull(sessions.current(newEdited).unsaved)
      val storedContent = sessions.current(EditedPreset.Stored(newId)).unsaved?.draft?.content ?: read(newId).content
      prompts.forEachIndexed { index, prompt ->
        assertEquals("edit-$index", storedContent.wrappers[prompt])
      }
    }
  }
}
