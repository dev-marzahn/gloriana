package dev.marzahn.gloriana.ui.settings.tavo

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.presets.PresetImportFailure
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.MoveResult
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.characters.CharacterImports
import dev.marzahn.gloriana.ui.characters.FailedFile
import dev.marzahn.gloriana.ui.characters.ImportNote
import dev.marzahn.gloriana.ui.library.ImportNoteCard
import dev.marzahn.gloriana.ui.presets.ImportFailureNote
import dev.marzahn.gloriana.ui.presets.PresetImportState
import dev.marzahn.gloriana.ui.presets.PresetImports
import dev.marzahn.gloriana.ui.presets.PresetsActions
import dev.marzahn.gloriana.ui.presets.PresetsContent
import dev.marzahn.gloriana.ui.presets.PresetsState
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.snack_tavo_timeout
import dev.marzahn.gloriana.ui.resources.tavo_import_title
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.testing.text
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
class TavoReviewBlockersUiTest {
  private fun latchedFile(name: String, latch: CountDownLatch): PickedFile = object : PickedFile {
    override val name: String = name
    override fun open(): OpenedFile {
      latch.await()
      return OpenedFile.Unavailable
    }
  }

  @Test
  fun r1B3TimeoutSnackbarUsesPluralVerb() = runBlocking {
    assertEquals(
      "Background time ran out: 1 item wasn't imported.",
      getPluralString(Res.plurals.snack_tavo_timeout, 1, 1),
    )
    assertEquals(
      "Background time ran out: 30 items weren't imported.",
      getPluralString(Res.plurals.snack_tavo_timeout, 30, 30),
    )
  }

  @HeavyUi
  @Test
  fun r1B1RunningPresetImportBlocksTavoAndShowsDisabledReason() = LiveLibrary.use { library ->
    val releasePreset = CountDownLatch(1)
    val presetImports = library.koin.get<PresetImports>()
    val tavoCoordinator = library.koin.get<TavoImportCoordinator>()
    val tempDir = Files.createTempDirectory("tavo-gate-preset")
    try {
      val dummy = tempDir.resolve("dummy.tbk").apply { Files.write(this, byteArrayOf()) }
      presetImports.start(latchedFile("blocking.json", releasePreset))
      assertFalse(tavoCoordinator.start(DesktopPickedFile(dummy)))

      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_settings)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty()
        }
        onAllNodes(hasScrollToNodeAction()).onFirst()
          .performScrollToNode(hasText(text(Res.string.tavo_import_title)))
        val notices = onAllNodes(hasText("Not while another import runs"))
        notices.assertCountEquals(2)
        notices[0].assertIsDisplayed()
        notices[1].assertIsDisplayed()
      }
    } finally {
      releasePreset.countDown()
      tempDir.toFile().deleteRecursively()
    }
  }

  @HeavyUi
  @Test
  fun r2B1RunningCharacterImportDisablesTavoRowInSettings() = LiveLibrary.use { library ->
    val releaseChar = CountDownLatch(1)
    val characterImports = library.koin.get<CharacterImports>()
    val tavoCoordinator = library.koin.get<TavoImportCoordinator>()
    val tempDir = Files.createTempDirectory("tavo-gate-char")
    try {
      val dummy = tempDir.resolve("dummy.tbk").apply { Files.write(this, byteArrayOf()) }
      characterImports.start(listOf(latchedFile("blocking.png", releaseChar)))
      assertFalse(tavoCoordinator.start(DesktopPickedFile(dummy)))

      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_settings)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty()
        }
        onAllNodes(hasScrollToNodeAction()).onFirst()
          .performScrollToNode(hasText(text(Res.string.tavo_import_title)))
        val notices = onAllNodes(hasText("Not while another import runs"))
        notices.assertCountEquals(2)
        notices[0].assertIsDisplayed()
        notices[1].assertIsDisplayed()
      }
    } finally {
      releaseChar.countDown()
      tempDir.toFile().deleteRecursively()
    }
  }

  @HeavyUi
  @Test
  fun r2B1RunningTavoImportDisablesEmptyPresetsAndLibraryCreateSheet() = LiveLibrary.use { library ->
    val releaseTavo = CountDownLatch(1)
    val database = library.koin.get<GlorianaDatabase>()
    runBlocking {
      database.useWriterConnection { conn ->
        conn.execSQL("DELETE FROM preset_entries")
        conn.execSQL("DELETE FROM preset_groups")
        conn.execSQL("DELETE FROM presets")
      }
    }
    val tavoCoordinator = library.koin.get<TavoImportCoordinator>()
    val characterImports = library.koin.get<CharacterImports>()
    val presetImports = library.koin.get<PresetImports>()
    val tempDir = Files.createTempDirectory("tavo-gate-tavo")
    try {
      val dummy = tempDir.resolve("dummy.json").apply { Files.write(this, byteArrayOf()) }
      assertTrue(tavoCoordinator.start(latchedFile("blocking.tbk", releaseTavo)))
      assertTrue(tavoCoordinator.state.value is ImportTaskState.Running)

      assertFalse(characterImports.start(listOf(DesktopPickedFile(dummy))))
      assertTrue(characterImports.state.value.running.isEmpty())

      assertFalse(presetImports.start(DesktopPickedFile(dummy)))
      assertFalse(presetImports.state.value.busy)

      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_library)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodes(hasText(text(Res.string.create))).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(text(Res.string.create)).performClick()
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodes(hasText("Import Character Cards")).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(3, onAllNodes(hasText("Not while another import runs")).fetchSemanticsNodes().size)
      }

      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_library)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodes(hasText(text(Res.string.library_kind_presets))).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(text(Res.string.library_kind_presets)).performClick()
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodes(hasText("No Presets yet")).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(text(Res.string.create)).performClick()
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodes(hasText("Import a Preset file")).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Import a Preset file").assertIsNotEnabled()
        onNodeWithText("Not while another import runs").assertIsDisplayed()
      }
    } finally {
      releaseTavo.countDown()
      tempDir.toFile().deleteRecursively()
    }
  }

  @HeavyUi
  @Test
  fun failureNoteAndImportNoteCardDisableChooseButtonsWithHint() {
    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.Compact) {
          ImportNoteCard(
            note = ImportNote.Failed(
              picked = 1,
              failures = listOf(FailedFile("bad.png", ImportFailure.NotACharacterCard)),
            ),
            onChoose = {},
            onDismiss = {},
            importDisabled = true,
          )
        }
      }
      onNodeWithText("Choose another file").assertIsNotEnabled()
      onNodeWithText("Not while another import runs").assertIsDisplayed()
    }

    runComposeUiTest {
      val moves = UserOrderMoves(
        CoroutineScope(Dispatchers.Unconfined),
        { _, _ -> MoveResult.Moved },
        emptyFlow(),
        PresetSummary::id,
      )
      val navigator = ShellNavigator(
        Destination.entries.associateWith { mutableListOf(it.root) },
        mutableStateOf(Destination.Library),
        mutableStateOf(LibraryKind.Presets),
      )
      setContent {
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          GlorianaTheme(WidthClass.Compact) {
            PresetsContent(
              state = PresetsState(
                listing = Listing.Loaded(emptyList(), defaultId = null),
                imports = PresetImportState(
                  failures = listOf(ImportFailureNote(1L, "bad.json", PresetImportFailure.NotAPreset)),
                ),
                otherImportRunning = true,
              ),
              actions = PresetsActions(),
              shown = RowsShown(null, null),
              kindPicker = {},
              moves = moves,
            )
          }
        }
      }
      onNodeWithText("Choose another file").assertIsNotEnabled()
      onNodeWithText("Not while another import runs").assertIsDisplayed()
    }
  }
}
