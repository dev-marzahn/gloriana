package dev.marzahn.gloriana.ui.presets

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.characters.DesktopExportDestination
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.PresetGroup
import dev.marzahn.gloriana.logic.presets.PresetImportFailure
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.navigation.QuitRequests
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add_entry
import dev.marzahn.gloriana.ui.resources.add_group
import dev.marzahn.gloriana.ui.resources.add_group_confirm
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.depth_error
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.discard
import dev.marzahn.gloriana.ui.resources.export
import dev.marzahn.gloriana.ui.resources.import_waiting
import dev.marzahn.gloriana.ui.resources.keep_editing
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.make_default
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.move_down
import dev.marzahn.gloriana.ui.resources.offer_copy
import dev.marzahn.gloriana.ui.resources.offer_dont_copy
import dev.marzahn.gloriana.ui.resources.preset_default_cant_delete
import dev.marzahn.gloriana.ui.resources.preset_entry_more
import dev.marzahn.gloriana.ui.resources.preset_entry_unnamed
import dev.marzahn.gloriana.ui.resources.rename
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.save_changes_first
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.awaitGone
import dev.marzahn.gloriana.ui.testing.awaitNode
import dev.marzahn.gloriana.ui.testing.awaitOnFrames
import dev.marzahn.gloriana.ui.testing.awaitSignal
import dev.marzahn.gloriana.ui.testing.inDetailHeader
import dev.marzahn.gloriana.ui.testing.withManualClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val PROMPTS =
  """"prompts": [
    {"identifier": "main", "name": "Main Prompt", "role": "system", "content": "Be vivid."},
    {"identifier": "chatHistory", "name": "Chat History", "marker": true},
    {"identifier": "nsfw", "name": "Auxiliary Prompt", "role": "system", "content": "Stay in character."}
  ],
  "prompt_order": [{"character_id": 100001, "order": [
    {"identifier": "main", "enabled": true},
    {"identifier": "chatHistory", "enabled": true},
    {"identifier": "nsfw", "enabled": true}
  ]}]"""

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PresetScreensTest {
  private val directory: Path = Files.createTempDirectory("gloriana-presets")

  @OptIn(ExperimentalPathApi::class)
  @AfterTest
  fun removeFiles() = directory.deleteRecursively()

  private fun presetFile(name: String, samplers: String = ""): DesktopPickedFile {
    val file = directory.resolve(name)
    file.writeText("{ $samplers $PROMPTS }")
    return DesktopPickedFile(file)
  }

  private suspend fun ComposeUiTest.openPresets(library: LiveLibrary) {
    setContent { library.Show { App() } }
    tap(hasContentDescription(getString(Res.string.destination_library)) and hasClickAction())
    tap(Res.string.library_kind_presets)
    awaitNode(hasText(library.defaultPreset().name))
    waitForIdle()
  }

  private suspend fun ComposeUiTest.tap(text: StringResource) = tap(hasText(getString(text)) and hasClickAction())

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    awaitNode(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private suspend fun menuOf(name: String) = hasContentDescription(getString(Res.string.more_for, name))

  private suspend fun ComposeUiTest.waitForPage(name: String) {
    awaitNode(menuOf(name).inDetailHeader())
  }

  private suspend fun ComposeUiTest.pageMenu(name: String) {
    waitForPage(name)
    onNode(menuOf(name).inDetailHeader()).performClick()
  }

  private fun LiveLibrary.imported(file: PickedFile) = koin.get<PresetImports>().start(file)

  private fun LiveLibrary.entries(id: Uuid): List<PresetEntry> = runBlocking {
    val stored = koin.get<PresetRepository>().preset(id).first() as StoredPreset.Readable
    stored.preset.content.entries
  }

  private fun draftNames(library: LiveLibrary, id: Uuid): List<String> =
    library.koin.get<PresetSessions>().current(EditedPreset.Stored(id))
      .unsaved?.draft?.content?.entries.orEmpty().map { it.name }

  private fun ComposeUiTest.waitForPreset(library: LiveLibrary): Uuid =
    awaitSignal("Preset import", { library.addedPresetsChanges().first() }) { it.isNotEmpty() }.single().id

  private fun ComposeUiTest.awaitEntries(
    library: LiveLibrary,
    id: Uuid,
    description: String,
    ready: (List<PresetEntry>) -> Boolean,
  ): List<PresetEntry> {
    val preset = library.koin.get<PresetRepository>().preset(id)
    val saved = awaitSignal(description, { preset.first() }) {
      it is StoredPreset.Readable && ready(it.preset.content.entries)
    }
    return (saved as StoredPreset.Readable).preset.content.entries
  }

  @Test
  fun importingAndAcceptingTheOfferCopiesTheSamplers() = runComposeUiTest {
    LiveLibrary.use { library ->
      val connection = library.created("Work")
      openPresets(library)
      library.imported(presetFile("Tuned.json", samplers = """"temperature": 0.7,"""))

      tap(hasText(getPluralString(Res.plurals.offer_copy, 1, 1)) and hasClickAction())

      val work = library.koin.get<ConnectionRepository>().connection(connection.id)
      awaitSignal("Work temperature copied from Tuned", { work.first() }) {
        it?.fields?.samplers?.temperature == 0.7
      }
      waitForPage("Tuned")
    }
  }

  @Test
  fun decliningTheOfferChangesNoConnection() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.created("Work")
      openPresets(library)
      library.imported(presetFile("Tuned.json", samplers = """"temperature": 0.7,"""))

      tap(Res.string.offer_dont_copy)

      waitForPage("Tuned")
      assertNull(library.connections().single().fields.samplers.temperature)
      assertEquals(listOf("Tuned"), library.addedPresets().map { it.name })
    }
  }

  private fun longFile(entries: Int): DesktopPickedFile {
    val indices = 1..entries
    val prompts = indices.joinToString { index ->
      """{"identifier": "e$index", "name": "Entry $index", "role": "system", "content": "Text $index"}"""
    }
    val order = indices.joinToString { """{"identifier": "e$it", "enabled": true}""" }
    val file = directory.resolve("LongPreset.json")
    file.writeText("""{"prompts": [$prompts], "prompt_order": [{"character_id": 100001, "order": [$order]}]}""")
    return DesktopPickedFile(file)
  }

  @Test
  fun theLastEntryTurnedOffAtTheBottomSavesFromThePinnedSave() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(longFile(entries = 20))
      val id = waitForPreset(library)
      awaitNode(menuOf("LongPreset").inDetailHeader())

      onAllNodes(isToggleable()).onLast().performScrollTo().performClick()
      waitForIdle()
      onNode(menuOf("LongPreset").inDetailHeader()).assertIsNotDisplayed()
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsDisplayed().performClick()

      val saved = awaitEntries(library, id, "Pinned Save disabling the last stored entry") { !it.last().enabled }
      assertEquals(List(19) { true } + false, saved.map { it.enabled })
    }
  }

  @Test
  fun movingAndTurningOffEntriesIsSavedOnlyOnSave() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(presetFile("Plain.json"))
      val id = waitForPreset(library)
      waitForPage("Plain")

      onAllNodes(hasText("Main Prompt") and hasClickAction()).onFirst()
        .performCustomAccessibilityActionWithLabel(getString(Res.string.move_down))
      onAllNodes(isToggleable()).onFirst().performClick()
      waitForIdle()
      assertEquals(listOf("Main Prompt", "Chat History", "Auxiliary Prompt"), library.entries(id).map { it.name })

      tap(Res.string.save)

      val saved = awaitEntries(library, id, "Chat History saved first") { it.first().name == "Chat History" }
      assertEquals(listOf("Chat History", "Main Prompt", "Auxiliary Prompt"), saved.map { it.name })
      assertEquals(listOf(false, true, true), saved.map { it.enabled })
    }
  }

  @Test
  fun theDefaultPresetHidesMakeDefaultAndCantBeDeleted() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val name = library.defaultPreset().name
      tap(hasText(name) and hasClickAction())
      pageMenu(name)

      awaitNode(hasText(getString(Res.string.preset_default_cant_delete)))
      assertTrue(onAllNodes(hasText(getString(Res.string.make_default))).fetchSemanticsNodes().isEmpty())
      onAllNodes(hasText(getString(Res.string.delete)) and hasClickAction()).onFirst().assertIsNotEnabled()
    }
  }

  @Test
  fun exportIsOfferedOnlyOnceSavedAndWritesTheSavedPreset() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(presetFile("Plain.json"))
      val id = waitForPreset(library)
      val export = hasText(getString(Res.string.export)) and hasClickAction()
      waitForPage("Plain")
      onAllNodes(isToggleable()).onFirst().performClick()
      pageMenu("Plain")
      awaitNode(hasText(getString(Res.string.save_changes_first)))
      onAllNodes(export).onFirst().assertIsNotEnabled()
      onAllNodes(isRoot()).onFirst().performTouchInput { click(Offset(1f, 1f)) }
      awaitGone(export)

      tap(Res.string.save)
      awaitEntries(library, id, "Main Prompt saved disabled") { !it.first().enabled }
      pageMenu("Plain")
      awaitNode(export)
      onAllNodes(export).onFirst().assertIsEnabled()
      assertTrue(onAllNodes(hasText(getString(Res.string.save_changes_first))).fetchSemanticsNodes().isEmpty())

      val target = directory.resolve("out.json")
      val exports = library.koin.get<PresetExports>()
      exports.start(id, SaveTarget(DesktopExportDestination(target), "out.json"))
      awaitSignal("Plain export to out.json", { exports.runs.state(id).first() }) { it == null }
      val content = target.readText()
      assertTrue(content.contains("Main Prompt"))
      val written = content.filterNot(Char::isWhitespace)
      assertTrue(written.contains("{\"identifier\":\"main\",\"enabled\":false}"))
    }
  }

  @Test
  fun aFileQueuedBehindAFailingImportWaitsAndTheFailureStays() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      val gate = CompletableDeferred<Unit>()
      val held = object : PickedFile {
        override val name = "Broken.json"

        override fun open(): OpenedFile = runBlocking {
          gate.await()
          OpenedFile.Unavailable
        }
      }

      library.imported(held)
      try {
        library.imported(presetFile("Plain.json"))
        awaitNode(hasText("Plain.json"))
        awaitNode(hasText(getString(Res.string.import_waiting)))
      } finally {
        gate.complete(Unit)
      }

      waitForPage("Plain")
      val failures = library.koin.get<PresetImports>().state.value.failures
      assertEquals(listOf("Broken.json" to PresetImportFailure.CantBeOpened), failures.map { it.fileName to it.reason })
    }
  }

  @Test
  fun leavingAPresetWithChangesAsksAndDiscardDropsThem() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(presetFile("Plain.json"))
      val id = waitForPreset(library)
      val page = isToggleable()
      waitForPage("Plain")
      onAllNodes(page).onFirst().performClick()
      val libraryItem = hasContentDescription(getString(Res.string.destination_library)) and hasClickAction()
      val sessions = library.koin.get<PresetSessions>()

      tap(libraryItem)
      tap(Res.string.keep_editing)
      awaitNode(page)
      assertTrue((sessions.current(EditedPreset.Stored(id)).unsaved?.hasChanges == true))

      tap(libraryItem)
      tap(Res.string.discard)
      awaitGone(page)
      assertFalse((sessions.current(EditedPreset.Stored(id)).unsaved?.hasChanges == true))
      assertTrue(library.entries(id).all { it.enabled })
    }
  }

  @Test
  fun quittingWithUnsavedPresetChangesAsksFirst() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(presetFile("Plain.json"))
      waitForPreset(library)
      waitForPage("Plain")
      onAllNodes(isToggleable()).onFirst().performClick()
      var quit = false

      library.koin.get<QuitRequests>().request(quit = { quit = true })

      awaitNode(hasText(getString(Res.string.changes_not_saved, "Plain")))
      assertFalse(quit)
      tap(Res.string.discard)
      awaitOnFrames("Quit callback after discarding Plain") { quit }
    }
  }

  @Test
  fun wrapperTextFollowsTheDraftWhenItIsDiscarded() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(presetFile("Plain.json"))
      val id = waitForPreset(library)
      val sessions = library.koin.get<PresetSessions>()
      waitForPage("Plain")
      tap(hasText(getString(WrapperPrompt.entries.first().title)) and hasClickAction())
      awaitNode(hasSetTextAction())

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Write in second person.")
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsEnabled()
      sessions.discard(EditedPreset.Stored(id))

      awaitGone(hasText("Write in second person."))
    }
  }

  private fun deepFile(): DesktopPickedFile {
    val file = directory.resolve("Deep.json")
    file.writeText(
      """{"prompts": [
        {"identifier": "main", "name": "Main Prompt", "role": "system", "content": "Be vivid."},
        {"identifier": "nsfw", "name": "Auxiliary Prompt", "role": "system", "content": "Stay in character.",
         "injection_position": 1, "injection_depth": 4}
      ],
      "prompt_order": [{"character_id": 100001, "order": [
        {"identifier": "main", "enabled": true}, {"identifier": "nsfw", "enabled": true}
      ]}]}""",
    )
    return DesktopPickedFile(file)
  }

  private fun inChatDepths(library: LiveLibrary, id: Uuid): List<Int?> =
    library.koin.get<PresetSessions>().current(EditedPreset.Stored(id)).unsaved?.draft?.content?.entries.orEmpty()
      .map { (it.placement as? EntryPlacement.InChat)?.depth }

  @Test
  fun anEmptyDepthBlocksSaveWithItsErrorAndAWholeNumberClearsIt() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(deepFile())
      val id = waitForPreset(library)
      waitForPage("Deep")
      tap(hasText("Auxiliary Prompt") and hasClickAction())
      val depthField = hasSetTextAction() and hasText("4")
      awaitNode(depthField)

      onAllNodes(depthField).onFirst().performTextReplacement("5")
      onAllNodes(hasSetTextAction() and hasText("5")).onFirst().performTextReplacement("")
      tap(Res.string.save)

      awaitNode(hasText(getString(Res.string.depth_error)))
      assertEquals(listOf(null, 5), inChatDepths(library, id))
      assertEquals(4, (library.entries(id).last().placement as EntryPlacement.InChat).depth)

      onAllNodes(hasSetTextAction() and hasText("")).onFirst().performTextReplacement("7")
      val error = hasText(getString(Res.string.depth_error))
      awaitGone(error)
      assertEquals(listOf(null, 7), inChatDepths(library, id))
    }
  }

  @Test
  fun theAddGroupSheetAddsANamedGroupToTheDraft() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(presetFile("Plain.json"))
      val id = waitForPreset(library)
      waitForPage("Plain")

      tap(Res.string.add_group)
      val groupNameField = hasSetTextAction() and hasText("") and hasAnyAncestor(isDialog())
      awaitNode(groupNameField)
      onAllNodes(groupNameField).onFirst().performTextReplacement("Extras")
      tap(Res.string.add_group_confirm)

      awaitOnFrames("Extras group in Plain draft") {
        library.koin.get<PresetSessions>().current(EditedPreset.Stored(id)).unsaved?.draft?.content?.rows.orEmpty()
          .filterIsInstance<PresetGroup>().map { it.name } == listOf("Extras")
      }
    }
  }

  @Test
  fun aGroupMenuNamesOnlyRenameAndDelete() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(presetFile("Plain.json"))
      waitForPreset(library)
      waitForPage("Plain")
      tap(Res.string.add_group)
      val groupNameField = hasSetTextAction() and hasText("") and hasAnyAncestor(isDialog())
      awaitNode(groupNameField)
      onAllNodes(groupNameField).onFirst().performTextReplacement("Extras")
      tap(Res.string.add_group_confirm)

      tap(menuOf("Extras"))

      val rename = hasText(getString(Res.string.rename)) and hasClickAction()
      awaitNode(rename)
      assertEquals(1, onAllNodes(rename).fetchSemanticsNodes().size)
      assertEquals(1, onAllNodes(hasText(getString(Res.string.delete)) and hasClickAction()).fetchSemanticsNodes().size)
      onNode(hasText("Rename group", substring = true, ignoreCase = true)).assertDoesNotExist()
      onNode(hasText("Delete group", substring = true, ignoreCase = true)).assertDoesNotExist()
    }
  }

  @Test
  fun draggingAnEntryJustPastHalfARowMovesItOnePlace() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(presetFile("Plain.json"))
      val id = waitForPreset(library)
      waitForPage("Plain")
      val row = onAllNodes(hasText("Main Prompt") and hasClickAction()).onFirst()
      val height = row.fetchSemanticsNode().size.height.toFloat()

      row.performTouchInput {
        down(Offset(HANDLE_X, height / 2))
        moveBy(Offset(0f, viewConfiguration.touchSlop))
        repeat(DRAG_STEPS) { moveBy(Offset(0f, height * DRAG_SHARE / DRAG_STEPS)) }
        up()
      }

      awaitOnFrames("Chat History first in the draft after dragging") {
        draftNames(library, id).firstOrNull() == "Chat History"
      }
      assertEquals(listOf("Chat History", "Main Prompt", "Auxiliary Prompt"), draftNames(library, id))
    }
  }

  @Test
  fun draggingAnEntryTowardTheBottomEdgeScrollsThePresetPage() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(longFile(entries = 14))
      val id = waitForPreset(library)
      waitForPage("LongPreset")

      val row = onAllNodes(hasText("Entry 1") and hasClickAction()).onFirst()
      val bounds = row.fetchSemanticsNode().boundsInRoot
      val targetY = 870f * density.density
      val stepY = (targetY - bounds.center.y) / DRAG_STEPS

      withManualClock {
        row.performTouchInput {
          down(Offset(HANDLE_X, bounds.height / 2f))
          moveBy(Offset(0f, viewConfiguration.touchSlop))
          repeat(DRAG_STEPS) { moveBy(Offset(0f, stepY)) }
        }
        repeat(30) { mainClock.advanceTimeByFrame() }
        row.performTouchInput { up() }
      }
      waitForIdle()

      val movedTo = draftNames(library, id).indexOf("Entry 1")
      assertTrue(movedTo >= 5, "edge scroll should carry Entry 1 past at least 5 entries, was $movedTo")
    }
  }

  @Test
  fun addAnEntrySitsAfterAddGroupPushesItsPageAndDiscardOrSaveHandlesIt() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(presetFile("Plain.json"))
      val id = waitForPreset(library)
      waitForPage("Plain")

      val addGroup = onAllNodes(hasText(getString(Res.string.add_group)) and hasClickAction()).onFirst()
      val addEntry = onAllNodes(hasText(getString(Res.string.add_entry)) and hasClickAction()).onFirst()
      addGroup.performScrollTo()
      addEntry.performScrollTo()
      assertTrue(addEntry.fetchSemanticsNode().boundsInRoot.top > addGroup.fetchSemanticsNode().boundsInRoot.top)

      addEntry.performClick()
      awaitNode(hasText(getString(Res.string.preset_entry_unnamed)))
      awaitNode(hasText("Entry 4 of 4 in Plain"))

      val session = library.koin.get<PresetSessions>().current(EditedPreset.Stored(id))
      val added = checkNotNull(session.unsaved).draft.content.entries.last()
      assertEquals("", added.name)
      assertEquals("", added.text)
      assertEquals(EntryRole.System, added.role)
      assertEquals(EntryPlacement.Relative, added.placement)
      assertTrue(added.enabled)
      assertFalse(added.filledByApp)

      onAllNodes(hasSetTextAction())[0].performScrollTo().performTextReplacement("Closing Beat")
      onAllNodes(hasSetTextAction())[1].performScrollTo().performTextReplacement("End gently.")
      onAllNodes(hasText("Plain") and !isSelectable() and hasClickAction()).onFirst().performClick()
      waitForPage("Plain")
      awaitNode(hasText("Closing Beat"))

      val libraryItem = hasContentDescription(getString(Res.string.destination_library)) and hasClickAction()
      tap(libraryItem)
      tap(Res.string.discard)
      awaitGone(hasText("Closing Beat"))
      assertEquals(listOf("Main Prompt", "Chat History", "Auxiliary Prompt"), library.entries(id).map { it.name })

      tap(hasText("Plain") and hasClickAction())
      waitForPage("Plain")
      assertEquals(0, onAllNodes(hasText("Closing Beat")).fetchSemanticsNodes().size)

      onAllNodes(hasText(getString(Res.string.add_entry)) and hasClickAction()).onFirst()
        .performScrollTo()
        .performClick()
      awaitNode(hasText(getString(Res.string.preset_entry_unnamed)))
      onAllNodes(hasSetTextAction())[0].performScrollTo().performTextReplacement("Style Note")
      onAllNodes(hasSetTextAction())[1].performScrollTo().performTextReplacement("Keep it brief.")
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().performScrollTo().performClick()

      val saved = awaitEntries(library, id, "Style Note saved last") { it.lastOrNull()?.name == "Style Note" }.last()
      assertEquals("Style Note", saved.name)
      assertEquals("Keep it brief.", saved.text)
      assertEquals(EntryRole.System, saved.role)
      assertEquals(EntryPlacement.Relative, saved.placement)
      assertTrue(saved.enabled)
    }
  }

  @Test
  fun deletingAnEntryFromItsPageReturnsEnablesSaveAndDiscardBringsItBack() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPresets(library)
      library.imported(presetFile("Plain.json"))
      val id = waitForPreset(library)
      waitForPage("Plain")

      tap(hasText("Auxiliary Prompt") and hasClickAction())
      awaitNode(hasText("Entry 3 of 3 in Plain"))

      tap(hasContentDescription(getString(Res.string.preset_entry_more)) and hasClickAction())
      tap(Res.string.delete)

      waitForPage("Plain")
      assertEquals(0, onAllNodes(hasText("Auxiliary Prompt")).fetchSemanticsNodes().size)
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsEnabled()

      val libraryItem = hasContentDescription(getString(Res.string.destination_library)) and hasClickAction()
      tap(libraryItem)
      tap(Res.string.discard)
      tap(hasText("Plain") and hasClickAction())
      waitForPage("Plain")
      awaitNode(hasText("Auxiliary Prompt"))
      assertEquals(listOf("Main Prompt", "Chat History", "Auxiliary Prompt"), library.entries(id).map { it.name })
    }
  }
}

private const val HANDLE_X = 24f
private const val DRAG_STEPS = 10
private const val DRAG_SHARE = 0.65f
