package dev.marzahn.gloriana.ui.presets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetImport
import dev.marzahn.gloriana.logic.presets.PresetImportResult
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.depth
import dev.marzahn.gloriana.ui.resources.depth_error
import dev.marzahn.gloriana.ui.resources.entry_how_sent
import dev.marzahn.gloriana.ui.resources.entry_in_chat_title
import dev.marzahn.gloriana.ui.resources.entry_in_order_title
import dev.marzahn.gloriana.ui.resources.entry_on
import dev.marzahn.gloriana.ui.resources.move_down
import dev.marzahn.gloriana.ui.resources.move_up
import dev.marzahn.gloriana.ui.resources.preset_entry_more
import dev.marzahn.gloriana.ui.resources.role_user
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.testing.backTo
import dev.marzahn.gloriana.ui.testing.heldClick
import dev.marzahn.gloriana.ui.testing.strongestContrastWithCorner
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.nio.file.Files
import kotlin.io.path.deleteIfExists
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val EDITED_DEPTH = 7
private const val ATTEMPTS = 2

private const val DEEP_PRESET =
  """{"prompts": [
    {"identifier": "main", "name": "Main Prompt", "role": "system", "content": "Be vivid."},
    {"identifier": "charDescription", "name": "Char Description", "marker": true},
    {"identifier": "nsfw", "name": "Auxiliary Prompt", "role": "system", "content": "Stay in character.",
     "injection_position": 1, "injection_depth": 4}
  ],
  "prompt_order": [{"character_id": 100001, "order": [
    {"identifier": "main", "enabled": true},
    {"identifier": "charDescription", "enabled": true},
    {"identifier": "nsfw", "enabled": true}
  ]}]}"""

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PresetEntryScreenTest {
  private fun LiveLibrary.deepPreset(): Preset = runBlocking {
    val file = Files.createTempFile("gloriana-deep", ".json").apply { writeText(DEEP_PRESET) }
    val result = koin.get<PresetImport>().import(DesktopPickedFile(file))
    file.deleteIfExists()
    val id = assertIs<PresetImportResult.Imported>(result).id
    storedPreset(id)
  }

  private fun LiveLibrary.storedPreset(id: Uuid): Preset = runBlocking {
    assertIs<StoredPreset.Readable>(koin.get<PresetRepository>().preset(id).first()).preset
  }

  private fun ComposeUiTest.showEntry(
    library: LiveLibrary,
    route: PresetEntryRoute,
    width: Dp = 400.dp,
  ): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        remember(navigator) { navigator.push(route, Destination.Library) }
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          Box(Modifier.size(width, 900.dp)) {
            GlorianaTheme(WidthClass.of(width)) {
              WithoutSystemBars { PresetEntryScreen(route) }
            }
          }
        }
      }
    }
    return navigator
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitForNone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher, inScroll: Boolean = true) {
    waitFor(matcher)
    val node = onAllNodes(matcher).onFirst()
    if (inScroll) node.performScrollTo()
    node.performSemanticsAction(SemanticsActions.OnClick)
    waitForIdle()
  }

  private fun ComposeUiTest.replace(shown: String, typed: String) {
    val field = hasSetTextAction() and hasText(shown)
    waitFor(field)
    onAllNodes(field).onFirst().performScrollTo().performTextReplacement(typed)
    waitForIdle()
  }

  private fun text(key: StringResource) = runBlocking { getString(key) }

  private fun ComposeUiTest.leftOf(key: StringResource): Float =
    onNodeWithText(text(key), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left

  @Test
  fun depthStartsLevelWithTheTextOfTheChoicesAtEveryWidth() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val route = PresetEntryRoute(PresetRoute(stored.id), stored.content.entries.last().id)

      listOf(400.dp, 700.dp, 1000.dp).forEach { width ->
        showEntry(library, route, width)
        waitFor(hasText(text(Res.string.depth)))
        assertEquals(leftOf(Res.string.entry_in_order_title), leftOf(Res.string.depth), "$width")
        assertEquals(leftOf(Res.string.entry_in_chat_title), leftOf(Res.string.depth), "$width")
      }
    }
  }

  @Test
  fun everyFieldSavesAndReadsBack() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val entry = stored.content.entries.first()
      val route = PresetEntryRoute(PresetRoute(stored.id), entry.id)
      showEntry(library, route)

      tap(isToggleable())
      tap(hasText(text(Res.string.role_user)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
      tap(hasText(text(Res.string.entry_in_chat_title)) and hasClickAction())
      replace("0", "$EDITED_DEPTH")
      replace("Main Prompt", "Roleplay Rules")
      replace("Be vivid.", "Write slowly and stay in character.")
      tap(hasText(text(Res.string.save)) and hasClickAction())

      waitUntil(timeoutMillis = WAIT_MILLIS) {
        library.storedPreset(stored.id).content.entries.first { it.id == entry.id }.name == "Roleplay Rules"
      }
      val reloaded = library.storedPreset(stored.id)
      val saved = reloaded.content.entries.first { it.id == entry.id }
      assertFalse(saved.enabled)
      assertEquals(PromptRole.User, saved.role)
      assertEquals(EntryPlacement.InChat(EDITED_DEPTH), saved.placement)
      assertEquals("Roleplay Rules", saved.name)
      assertEquals("Write slowly and stay in character.", saved.text)

      showEntry(library, route)
      waitFor(hasSetTextAction() and hasText("Roleplay Rules"))
      waitFor(hasSetTextAction() and hasText("Write slowly and stay in character."))
      waitFor(hasSetTextAction() and hasText("$EDITED_DEPTH"))
    }
  }

  @Test
  fun blankNameBlocksSaveAndLeavingWithAnError() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val entry = stored.content.entries.first()
      val route = PresetEntryRoute(PresetRoute(stored.id), entry.id)
      val navigator = showEntry(library, route)

      replace("Be vivid.", "Updated text.")
      replace("Main Prompt", "   ")
      tap(hasText(text(Res.string.save)) and hasClickAction())

      waitFor(hasText("Give this entry a name."))
      assertEquals("Be vivid.", library.storedPreset(stored.id).content.entries.first { it.id == entry.id }.text)

      tap(backTo(stored.name), inScroll = false)
      assertTrue(route in navigator.stack(Destination.Library))
      waitFor(hasText("Give this entry a name."))

      replace("   ", "Updated Role")
      waitForNone(hasText("Give this entry a name."))
      tap(hasText(text(Res.string.save)) and hasClickAction())
      waitUntil(timeoutMillis = WAIT_MILLIS) {
        library.storedPreset(stored.id).content.entries.first { it.id == entry.id }.name == "Updated Role"
      }
    }
  }

  private fun assertEveryRefusalFocuses(stored: String, refused: String, otherField: String) = runComposeUiTest {
    LiveLibrary.use { library ->
      val preset = library.deepPreset()
      showEntry(library, PresetEntryRoute(PresetRoute(preset.id), preset.content.entries.last().id))
      replace(stored, refused)
      val field = onNode(hasSetTextAction() and hasText(refused))

      repeat(ATTEMPTS) {
        onNode(hasSetTextAction() and hasText(otherField)).requestFocus()
        field.assertIsNotFocused()

        tap(backTo(preset.name), inScroll = false)
        field.assertIsFocused()
      }
    }
  }

  @Test
  fun everyRefusedNameTakesFocusBackToItsField() =
    assertEveryRefusalFocuses(stored = "Auxiliary Prompt", refused = "   ", otherField = "4")

  @Test
  fun everyRefusedDepthTakesFocusBackToItsField() =
    assertEveryRefusalFocuses(stored = "4", refused = "4a", otherField = "Auxiliary Prompt")

  @Test
  fun savingPutsTheStoredDepthBackInPlaceOfABadOne() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val entry = stored.content.entries.last()
      showEntry(library, PresetEntryRoute(PresetRoute(stored.id), entry.id))

      replace("4", "4a")
      tap(hasText(text(Res.string.entry_in_order_title)) and hasClickAction())
      tap(hasText(text(Res.string.save)) and hasClickAction())
      waitUntil(timeoutMillis = WAIT_MILLIS) {
        library.storedPreset(stored.id).content.entries.last().placement == EntryPlacement.Relative
      }
      tap(hasText(text(Res.string.entry_in_chat_title)) and hasClickAction())

      waitFor(hasSetTextAction() and hasText("0"))
      waitForNone(hasSetTextAction() and hasText("4a"))
    }
  }

  private fun assertChecksTheEntryAsLastEntered(pressed: (Preset) -> SemanticsMatcher) = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val entry = stored.content.entries.last()
      val route = PresetEntryRoute(PresetRoute(stored.id), entry.id)
      val sessions = library.koin.get<PresetSessions>()
      val navigator = showEntry(library, route)
      replace("Auxiliary Prompt", "Style")
      replace("4", "4a")
      tap(hasText(text(Res.string.entry_in_order_title)) and hasClickAction())
      waitForNone(hasText("4a"))
      val press = heldClick(pressed(stored) and hasClickAction())

      runOnIdle {
        val backInTheChat = PresetIntent.SetPlacement(entry.id, EntryPlacement.InChat(4))
        sessions.edit(EditedPreset.Stored(stored.id), stored, backInTheChat)
        press()
      }

      waitFor(hasText(text(Res.string.depth_error)))
      assertTrue(route in navigator.stack(Destination.Library))
      assertEquals(entry.name, library.storedPreset(stored.id).content.entries.last().name)
    }
  }

  @Test
  fun saveChecksTheDepthOfAnEntryJustPutBackInTheChat() =
    assertChecksTheEntryAsLastEntered { hasText(text(Res.string.save)) }

  @Test
  fun backChecksTheDepthOfAnEntryJustPutBackInTheChat() = assertChecksTheEntryAsLastEntered { backTo(it.name) }

  @Test
  fun filledByAppEntryKeepsTextReadOnlyWhileOnToggleSaves() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val filled = stored.content.entries.first { it.filledByApp }
      showEntry(library, PresetEntryRoute(PresetRoute(stored.id), filled.id))

      waitFor(hasText("Gloriana fills this in with", substring = true))
      assertEquals(0, onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
      tap(isToggleable())
      tap(hasText(text(Res.string.save)) and hasClickAction())

      waitUntil(timeoutMillis = WAIT_MILLIS) {
        !library.storedPreset(stored.id).content.entries.first { it.id == filled.id }.enabled
      }
    }
  }

  private fun ComposeUiTest.contrastOf(key: StringResource): Float {
    val label = onNodeWithText(text(key), useUnmergedTree = true).performScrollTo()
    return label.captureToImage().toPixelMap().strongestContrastWithCorner()
  }

  @Test
  fun placementChoicesOfAFilledByAppEntryFadeTheirLabels() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val filled = stored.content.entries.first { it.filledByApp }
      showEntry(library, PresetEntryRoute(PresetRoute(stored.id), filled.id))
      waitFor(hasText(text(Res.string.entry_on)))

      val fadedAtMost = contrastOf(Res.string.entry_on) / 2
      listOf(Res.string.entry_in_order_title, Res.string.entry_in_chat_title).forEach { title ->
        assertTrue(contrastOf(title) < fadedAtMost, "${text(title)} is drawn at full strength")
      }
    }
  }

  @Test
  fun anEntryOpenedWithItsDraftOutsideTheChatGoesBackAtItsStoredDepth() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val entry = stored.content.entries.last()
      val sessions = library.koin.get<PresetSessions>()
      sessions.edit(
        EditedPreset.Stored(stored.id),
        stored,
        PresetIntent.SetPlacement(entry.id, EntryPlacement.Relative),
      )
      showEntry(library, PresetEntryRoute(PresetRoute(stored.id), entry.id))

      tap(hasText(text(Res.string.entry_in_chat_title)) and hasClickAction())

      val shown = checkNotNull(sessions.current(EditedPreset.Stored(stored.id)).unsaved).draft.content.entries.last()
      assertEquals(EntryPlacement.InChat(4), shown.placement)
    }
  }

  @Test
  fun entryTextResyncsWhenTheDraftIsDiscarded() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val entry = stored.content.entries.first()
      val sessions = library.koin.get<PresetSessions>()
      showEntry(library, PresetEntryRoute(PresetRoute(stored.id), entry.id))

      replace("Be vivid.", "Unsaved draft text.")
      waitFor(hasSetTextAction() and hasText("Unsaved draft text."))

      sessions.discard(EditedPreset.Stored(stored.id))
      waitFor(hasSetTextAction() and hasText("Be vivid."))
      waitForNone(hasSetTextAction() and hasText("Unsaved draft text."))
    }
  }

  @Test
  fun pageTitleShowsTrimmedDraftNameAndFallsBackToStoredNameWhenBlank() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val entry = stored.content.entries.first()
      showEntry(library, PresetEntryRoute(PresetRoute(stored.id), entry.id))

      replace("Main Prompt", "  Roleplay Rules  ")
      waitFor(hasText("Roleplay Rules") and !hasSetTextAction())

      replace("  Roleplay Rules  ", "   ")
      waitFor(hasText("Main Prompt") and !hasSetTextAction())
      waitForNone(hasText("Roleplay Rules"))
    }
  }

  @Test
  fun aPageOfAnEntryThePresetNoLongerHasCloses() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val route = PresetEntryRoute(PresetRoute(stored.id), Uuid.random())
      val navigator = showEntry(library, route)
      waitUntil(timeoutMillis = WAIT_MILLIS) { route !in navigator.stack(Destination.Library) }
    }
  }

  @Test
  fun filledByAppEntryHasNoDeleteMenu() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val filled = stored.content.entries.first { it.filledByApp }
      showEntry(library, PresetEntryRoute(PresetRoute(stored.id), filled.id))

      waitFor(hasText("Gloriana fills this in with", substring = true))
      assertEquals(0, onAllNodes(hasContentDescription(text(Res.string.preset_entry_more))).fetchSemanticsNodes().size)
      assertEquals(0, onAllNodes(hasText(text(Res.string.delete))).fetchSemanticsNodes().size)
    }
  }

  @Test
  fun deletingAnEntryRemovesItFromTheDraftAndClosesItsPage() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val entry = stored.content.entries.last()
      val route = PresetEntryRoute(PresetRoute(stored.id), entry.id)
      val navigator = showEntry(library, route)

      tap(hasContentDescription(text(Res.string.preset_entry_more)) and hasClickAction(), inScroll = false)
      tap(hasText(text(Res.string.delete)) and hasClickAction())

      waitUntil(timeoutMillis = WAIT_MILLIS) { route !in navigator.stack(Destination.Library) }
      val draft = checkNotNull(library.koin.get<PresetSessions>().current(EditedPreset.Stored(stored.id)).unsaved).draft
      assertFalse(draft.content.entries.any { it.id == entry.id })
    }
  }

  @Test
  fun entryPageHasSaveAloneWithoutMoveUpOrMoveDownButtons() = runComposeUiTest {
    LiveLibrary.use { library ->
      val stored = library.deepPreset()
      val middle = stored.content.entries[1]
      showEntry(library, PresetEntryRoute(PresetRoute(stored.id), middle.id))

      waitFor(hasText(text(Res.string.save)) and hasClickAction())
      assertEquals(0, onAllNodes(hasText(text(Res.string.move_up))).fetchSemanticsNodes().size)
      assertEquals(0, onAllNodes(hasText(text(Res.string.move_down))).fetchSemanticsNodes().size)
      val panelTop = onAllNodes(hasText(text(Res.string.entry_how_sent))).fetchSemanticsNodes().first().boundsInRoot.top
      val buttonsAbovePanel = onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        .fetchSemanticsNodes()
        .filter { it.boundsInRoot.bottom <= panelTop }
      val labels = buttonsAbovePanel
        .flatMap { it.config.getOrElse(SemanticsProperties.Text) { emptyList() } }
        .map { it.text }
      onNode(backTo(stored.name)).assertExists()
      assertEquals(listOf(text(Res.string.save)), labels)
    }
  }
}
