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
import dev.marzahn.gloriana.ui.testing.inDetailHeader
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

private const val WAIT_MILLIS = 10_000L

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

  private suspend fun ComposeUiTest.openPresets(
    library: LiveLibrary,
    awaitNode: (SemanticsMatcher) -> Unit = { waitFor(it) },
  ) {
    setContent { library.Show { App() } }
    val destination = hasContentDescription(getString(Res.string.destination_library)) and hasClickAction()
    val presets = hasText(getString(Res.string.library_kind_presets)) and hasClickAction()
    for (matcher in listOf(destination, presets)) {
      awaitNode(matcher)
      onAllNodes(matcher).onFirst().performClick()
    }
    awaitNode(hasText(library.defaultPreset().name))
    waitForIdle()
  }

  private suspend fun ComposeUiTest.tap(text: StringResource) = tap(hasText(getString(text)) and hasClickAction())

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private suspend fun menuOf(name: String) = hasContentDescription(getString(Res.string.more_for, name))

  private suspend fun ComposeUiTest.waitForPage(name: String) {
    waitFor(menuOf(name).inDetailHeader())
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

  private fun ComposeUiTest.awaitOnFrames(description: String, ready: () -> Boolean) {
    val start = mainClock.currentTime
    while (!ready()) {
      check(mainClock.currentTime - start < WAIT_MILLIS) { description }
      mainClock.advanceTimeByFrame()
    }
  }

  private fun ComposeUiTest.waitForPreset(library: LiveLibrary): Uuid {
    awaitOnFrames("Preset import did not finish") { library.addedPresets().isNotEmpty() }
    return library.addedPresets().single().id
  }

  @Test
  fun importingAndAcceptingTheOfferCopiesTheSamplers() = runComposeUiTest {
    LiveLibrary.use { library ->
      val connection = library.created("Work")
      openPresets(library)
      library.imported(presetFile("Tuned.json", samplers = """"temperature": 0.7,"""))

      tap(hasText(getPluralString(Res.plurals.offer_copy, 1, 1)) and hasClickAction())

      waitUntil(timeoutMillis = WAIT_MILLIS) {
        library.connections().single { it.id == connection.id }.fields.samplers.temperature == 0.7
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
      fun awaitNode(matcher: SemanticsMatcher) {
        val nodes = onAllNodes(matcher)
        awaitOnFrames("Missing node: $matcher") { nodes.fetchSemanticsNodes().isNotEmpty() }
      }
      openPresets(library, ::awaitNode)
      library.imported(longFile(entries = 20))
      val id = waitForPreset(library)
      awaitNode(menuOf("LongPreset").inDetailHeader())

      onAllNodes(isToggleable()).onLast().performScrollTo().performClick()
      waitForIdle()
      onNode(menuOf("LongPreset").inDetailHeader()).assertIsNotDisplayed()
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsDisplayed().performClick()

      awaitOnFrames("Pinned Save did not disable the last stored entry") { !library.entries(id).last().enabled }
      assertEquals(List(19) { true } + false, library.entries(id).map { it.enabled })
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

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.entries(id).first().name == "Chat History" }
      val saved = library.entries(id)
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

      waitFor(hasText(getString(Res.string.preset_default_cant_delete)))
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
      waitFor(hasText(getString(Res.string.save_changes_first)))
      onAllNodes(export).onFirst().assertIsNotEnabled()
      onAllNodes(isRoot()).onFirst().performTouchInput { click(Offset(1f, 1f)) }
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(export).fetchSemanticsNodes().isEmpty() }

      tap(Res.string.save)
      waitUntil(timeoutMillis = WAIT_MILLIS) { !library.entries(id).first().enabled }
      pageMenu("Plain")
      waitFor(export)
      onAllNodes(export).onFirst().assertIsEnabled()
      assertTrue(onAllNodes(hasText(getString(Res.string.save_changes_first))).fetchSemanticsNodes().isEmpty())

      val target = directory.resolve("out.json")
      library.koin.get<PresetExports>().start(id, SaveTarget(DesktopExportDestination(target), "out.json"))
      waitUntil(timeoutMillis = WAIT_MILLIS) { Files.exists(target) && target.readText().contains("Main Prompt") }
      val written = target.readText().filterNot(Char::isWhitespace)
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
      library.imported(presetFile("Plain.json"))
      waitFor(hasText("Plain.json"))
      waitFor(hasText(getString(Res.string.import_waiting)))
      gate.complete(Unit)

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
      waitFor(page)
      assertTrue((sessions.current(EditedPreset.Stored(id)).unsaved?.hasChanges == true))

      tap(libraryItem)
      tap(Res.string.discard)
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(page).fetchSemanticsNodes().isEmpty() }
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

      waitFor(hasText(getString(Res.string.changes_not_saved, "Plain")))
      assertFalse(quit)
      tap(Res.string.discard)
      waitUntil(timeoutMillis = WAIT_MILLIS) { quit }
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
      waitFor(hasSetTextAction())

      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Write in second person.")
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsEnabled()
      sessions.discard(EditedPreset.Stored(id))

      waitUntil(timeoutMillis = WAIT_MILLIS) {
        onAllNodes(hasText("Write in second person.")).fetchSemanticsNodes().isEmpty()
      }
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
      waitFor(depthField)

      onAllNodes(depthField).onFirst().performTextReplacement("5")
      onAllNodes(hasSetTextAction() and hasText("5")).onFirst().performTextReplacement("")
      tap(Res.string.save)

      waitFor(hasText(getString(Res.string.depth_error)))
      assertEquals(listOf(null, 5), inChatDepths(library, id))
      assertEquals(4, (library.entries(id).last().placement as EntryPlacement.InChat).depth)

      onAllNodes(hasSetTextAction() and hasText("")).onFirst().performTextReplacement("7")
      val error = hasText(getString(Res.string.depth_error))
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(error).fetchSemanticsNodes().isEmpty() }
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
      waitFor(groupNameField)
      onAllNodes(groupNameField).onFirst().performTextReplacement("Extras")
      tap(Res.string.add_group_confirm)

      waitUntil(timeoutMillis = WAIT_MILLIS) {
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
      waitFor(groupNameField)
      onAllNodes(groupNameField).onFirst().performTextReplacement("Extras")
      tap(Res.string.add_group_confirm)

      tap(menuOf("Extras"))

      val rename = hasText(getString(Res.string.rename)) and hasClickAction()
      waitFor(rename)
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

      waitUntil(timeoutMillis = WAIT_MILLIS) { draftNames(library, id).firstOrNull() == "Chat History" }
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

      mainClock.autoAdvance = false
      row.performTouchInput {
        down(Offset(HANDLE_X, bounds.height / 2f))
        moveBy(Offset(0f, viewConfiguration.touchSlop))
        repeat(DRAG_STEPS) { moveBy(Offset(0f, stepY)) }
      }
      repeat(30) { mainClock.advanceTimeByFrame() }
      row.performTouchInput { up() }
      mainClock.autoAdvance = true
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
      waitFor(hasText(getString(Res.string.preset_entry_unnamed)))
      waitFor(hasText("Entry 4 of 4 in Plain"))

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
      waitFor(hasText("Closing Beat"))

      val libraryItem = hasContentDescription(getString(Res.string.destination_library)) and hasClickAction()
      tap(libraryItem)
      tap(Res.string.discard)
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText("Closing Beat")).fetchSemanticsNodes().isEmpty() }
      assertEquals(listOf("Main Prompt", "Chat History", "Auxiliary Prompt"), library.entries(id).map { it.name })

      tap(hasText("Plain") and hasClickAction())
      waitForPage("Plain")
      assertEquals(0, onAllNodes(hasText("Closing Beat")).fetchSemanticsNodes().size)

      onAllNodes(hasText(getString(Res.string.add_entry)) and hasClickAction()).onFirst()
        .performScrollTo()
        .performClick()
      waitFor(hasText(getString(Res.string.preset_entry_unnamed)))
      onAllNodes(hasSetTextAction())[0].performScrollTo().performTextReplacement("Style Note")
      onAllNodes(hasSetTextAction())[1].performScrollTo().performTextReplacement("Keep it brief.")
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().performScrollTo().performClick()

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.entries(id).lastOrNull()?.name == "Style Note" }
      val saved = library.entries(id).last()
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
      waitFor(hasText("Entry 3 of 3 in Plain"))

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
      waitFor(hasText("Auxiliary Prompt"))
      assertEquals(listOf("Main Prompt", "Chat History", "Auxiliary Prompt"), library.entries(id).map { it.name })
    }
  }
}

private const val HANDLE_X = 24f
private const val DRAG_STEPS = 10
private const val DRAG_SHARE = 0.65f
