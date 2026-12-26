package dev.marzahn.gloriana.ui.settings.tavo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportReport
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportState
import dev.marzahn.gloriana.logic.tavo.TavoBackupProblem
import dev.marzahn.gloriana.logic.tavo.TavoFailedItem
import dev.marzahn.gloriana.logic.tavo.TavoImportedDetail
import dev.marzahn.gloriana.logic.tavo.TavoImportedItem
import dev.marzahn.gloriana.logic.tavo.TavoItemFailure
import dev.marzahn.gloriana.logic.tavo.TavoItemKind
import dev.marzahn.gloriana.logic.tavo.TavoSkipReason
import dev.marzahn.gloriana.logic.tavo.TavoSkippedItem
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.files.FilePicker
import dev.marzahn.gloriana.ui.files.FilePickerFactory
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_chats
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.settings_group_import
import dev.marzahn.gloriana.ui.resources.tavo_fail_damaged
import dev.marzahn.gloriana.ui.resources.tavo_import_title
import dev.marzahn.gloriana.ui.settings.ConnectionsList
import dev.marzahn.gloriana.ui.settings.SettingsItem
import dev.marzahn.gloriana.ui.settings.SettingsRows
import dev.marzahn.gloriana.ui.settings.SettingsState
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.assertEvenGutters
import dev.marzahn.gloriana.ui.testing.assertStacked
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.testing.touchBounds
import dev.marzahn.gloriana.ui.navigation.DetailMaxWidth
import dev.marzahn.gloriana.ui.navigation.LocalDetailColumnInset
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.outputStream
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val MANY_ROWS = 2_100
private const val TWO_GIB = 2_147_483_648L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class TavoImportUiTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  @Test
  fun d1SettingsEntrySitsLastAndTappingOpensSingleTbkPicker() = LiveLibrary.use { library ->
    val rows = SettingsRows(SettingsState(ConnectionsList.Loaded(emptyList())), inPane = false, reordering = false)
    assertEquals(
      listOf(
        SettingsItem.Group(Res.string.settings_group_import),
        SettingsItem.Row.SillyTavernImport,
        SettingsItem.Row.TavoImport,
      ),
      rows.after.takeLast(3),
    )

    var requestedChoice: FileChoice? = null
    library.koin.declare<FilePickerFactory>(FilePickerFactory { choice, _ -> FilePicker { requestedChoice = choice } })
    runComposeUiTest {
      setContent { library.Show { App() } }
      tapDestination(Res.string.destination_settings)
      waitFor(hasScrollToNodeAction())
      onAllNodes(hasScrollToNodeAction()).onFirst()
        .performScrollToNode(hasText(text(Res.string.tavo_import_title)))
      onNodeWithText(text(Res.string.settings_group_import)).assertIsDisplayed()
      onNodeWithText(text(Res.string.tavo_import_title)).performClick()
    }

    val choice = assertNotNull(requestedChoice)
    assertEquals(listOf("tbk"), choice.extensions)
    assertFalse(choice.several)
    assertEquals(listOf("*/*"), choice.mimeTypes)
  }

  @Test
  fun d2ProgressShowsOnImportPageAndLeavingLeavesImportRunning() = LiveLibrary.use { library ->
    val tempDir = Files.createTempDirectory("tavo-ui-test")
    val releaseOpen = CountDownLatch(1)
    try {
      val backup = writeSyntheticBackup(tempDir.resolve("sample.tbk"), cardNames = listOf("Aria", "Bram"))
      val gatedFile = object : PickedFile {
        override val name: String = "sample.tbk"
        override fun open(): OpenedFile {
          releaseOpen.await()
          return DesktopPickedFile(backup).open()
        }
      }
      val coordinator = library.koin.get<TavoImportCoordinator>()
      library.koin.declare<FilePickerFactory>(
        FilePickerFactory { _, onPick -> FilePicker { onPick(listOf(gatedFile)) } },
      )
      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_settings)
        waitFor(hasScrollToNodeAction())
        onAllNodes(hasScrollToNodeAction()).onFirst()
          .performScrollToNode(hasText(text(Res.string.tavo_import_title)))
        onNodeWithText(text(Res.string.tavo_import_title)).performClick()

        waitFor(hasText("Importing a Tavo backup"))
        onNodeWithText("sample.tbk").assertIsDisplayed()
        assertTrue(onAllNodes(hasText("Reading the backup…")).fetchSemanticsNodes().isNotEmpty())

        tapDestination(Res.string.destination_chats)
        assertTrue(coordinator.state.value is ImportTaskState.Running)
        releaseOpen.countDown()
        waitUntil(timeoutMillis = WAIT_MILLIS) { coordinator.state.value is ImportTaskState.Finished }

        tapDestination(Res.string.destination_settings)
        waitFor(hasScrollToNodeAction())
        onAllNodes(hasScrollToNodeAction()).onFirst()
          .performScrollToNode(hasText("Last import: 2 imported, 0 skipped, 0 failed"))
        onNodeWithText("Last import: 2 imported, 0 skipped, 0 failed").performClick()

        waitFor(hasText("Tavo backup imported"))
        onNodeWithText("Imported 2").assertIsDisplayed()
      }
      val stored = runBlocking { library.koin.get<CharacterRepository>().characters().first() }
      assertEquals(2, stored.size)
    } finally {
      releaseOpen.countDown()
      tempDir.toFile().deleteRecursively()
    }
  }

  @Test
  fun d3ResultListsImportedSkippedAndFailedWithReasonsAndHandlesOver2000Rows() {
    val imported = (1..MANY_ROWS).map { index ->
      val detail = when (index) {
        2 -> TavoImportedDetail.Updated
        3 -> TavoImportedDetail.Copied
        else -> TavoImportedDetail.New
      }
      TavoImportedItem(name = "Character $index", kind = TavoItemKind.Character, id = Uuid.random(), detail = detail)
    } + TavoImportedItem(
      name = "Aria",
      kind = TavoItemKind.Chat,
      id = Uuid.random(),
      detail = TavoImportedDetail.ChatMessages(12),
    )
    val skipped = listOf(
      TavoSkippedItem("Existing", TavoItemKind.Character, TavoSkipReason.DuplicateLeftOut),
      TavoSkippedItem("", TavoItemKind.ApiKey, TavoSkipReason.ApiKeysNotImported, count = 2),
    )
    val failed = listOf(
      TavoFailedItem("Broken", TavoItemKind.Character, TavoItemFailure.Damaged),
      TavoFailedItem("Ghost", TavoItemKind.Chat, TavoItemFailure.MissingCharacter("Ghost")),
    )
    val report = TavoBackupImportReport(imported = imported, skipped = skipped, failed = failed)

    runComposeUiTest {
      setResult(report, fileName = "big.tbk")
      onNodeWithText("Tavo backup imported, with failures").assertIsDisplayed()
      onNodeWithText("Failed 2").assertIsDisplayed()
      onNodeWithText("Couldn't be read: this part of the backup is damaged.").assertIsDisplayed()
      onNodeWithText("Its Character, Ghost, isn't in your library.").assertIsDisplayed()

      onNodeWithText("Skipped 2").performClick()
      onNodeWithText("Already in your library: you kept the one you have.").assertIsDisplayed()
      onNodeWithText("API keys aren't imported.").assertIsDisplayed()

      onNodeWithText("Imported ${MANY_ROWS + 1}").performClick()
      onNodeWithText("Character 1").assertIsDisplayed()
      onNodeWithText("Updated the one in your library").assertIsDisplayed()
      onNodeWithText("Imported as a copy").assertIsDisplayed()
      onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Chat with Aria"))
      onNodeWithText("Chat with Aria").assertIsDisplayed()
      onNodeWithText("12 messages").assertIsDisplayed()
    }
  }

  @Test
  fun d3ZeroCountSegmentsAreDisabled() {
    val report = TavoBackupImportReport(
      imported = listOf(TavoImportedItem("Aria", TavoItemKind.Character, Uuid.random(), TavoImportedDetail.New)),
      skipped = emptyList(),
      failed = emptyList(),
    )
    runComposeUiTest {
      setResult(report, fileName = "clean.tbk")
      onNodeWithText("Tavo backup imported").assertIsDisplayed()
      onNodeWithText("Skipped 0").assertIsNotEnabled()
      onNodeWithText("Failed 0").assertIsNotEnabled()
    }
  }

  @Test
  fun d4NewerUnreadableAndTooBigBackupsShowFailureNoteAndStoreNothing() = LiveLibrary.use { library ->
    val tempDir = Files.createTempDirectory("tavo-fail-test")
    try {
      val coordinator = library.koin.get<TavoImportCoordinator>()
      assertFileFailure(
        coordinator,
        writeNewerBackup(tempDir.resolve("newer.tbk")),
        "newer.tbk is from a newer Tavo (2.0.0).",
      )
      assertFileFailure(
        coordinator,
        tempDir.resolve("corrupt.tbk").apply { writeBytes("not a zip".encodeToByteArray()) },
        "corrupt.tbk is damaged and can't be read.",
      )
      assertFileFailure(
        coordinator,
        writePlainZip(tempDir.resolve("other.tbk")),
        "other.tbk isn't a Tavo backup.",
      )
      assertStateFailure(
        ImportTaskState.Finished(
          sourceName = "huge.tbk",
          meta = Unit,
          outcome = ImportOutcome.Failed(TavoBackupProblem.NotEnoughStorage(TWO_GIB)),
        ),
        "There isn't enough storage to read huge.tbk.",
        "2.0 GB",
      )
      val stored = runBlocking { library.koin.get<CharacterRepository>().characters().first() }
      assertTrue(stored.isEmpty())
    } finally {
      tempDir.toFile().deleteRecursively()
    }
  }

  @Test
  fun resultPagePartsAndRowsNeverOverlapPerWidthClass() {
    assertPartsAndRowsFollowEachOther(WidthClass.Compact)
    assertWrappedExplanationPushesTheNextRowDown(WidthClass.Compact, wrapWidth = 360.dp)
    assertPartsAndRowsFollowEachOther(WidthClass.Medium)
    assertWrappedExplanationPushesTheNextRowDown(WidthClass.Medium, wrapWidth = 360.dp)
    assertPartsAndRowsFollowEachOther(WidthClass.Expanded)
    assertWrappedExplanationPushesTheNextRowDown(WidthClass.Expanded, wrapWidth = 300.dp)
  }

  @Test
  fun mediumWidthRunningAndFailurePagesAreNotCentredInADetailColumn() {
    val mediumWidth = 750.dp
    val centredColumnLeft = (mediumWidth - DetailMaxWidth) / 2
    runComposeUiTest {
      setTavoImport(
        ImportTaskState.Running(
          sourceName = "medium.tbk",
          meta = Unit,
          reading = true,
          progress = TaskProgress(done = 0, of = 0),
          kinds = emptyList(),
        ),
        widthClass = WidthClass.Medium,
        width = mediumWidth,
      )
      val titleLeft = onNodeWithText("Importing a Tavo backup").getUnclippedBoundsInRoot().left
      assertTrue(titleLeft < centredColumnLeft, "the title starts at $titleLeft")
    }
    runComposeUiTest {
      setTavoImport(
        ImportTaskState.Finished(
          sourceName = "broken.tbk",
          meta = Unit,
          outcome = ImportOutcome.Failed(TavoBackupProblem.Damaged),
        ),
        widthClass = WidthClass.Medium,
        width = mediumWidth,
      )
      val titleLeft = onNodeWithText("Tavo backup not imported").getUnclippedBoundsInRoot().left
      assertTrue(titleLeft < centredColumnLeft, "the title starts at $titleLeft")
    }
  }

  @Test
  fun resultSegmentsRunToTheEdgesWithGutterAndDetailPanePadding() {
    val report = TavoBackupImportReport(
      imported = listOf(TavoImportedItem("Alba", TavoItemKind.Persona, Uuid.random(), TavoImportedDetail.New)),
      skipped = listOf(TavoSkippedItem("Bram", TavoItemKind.Persona, TavoSkipReason.AlreadyInLibrary)),
      failed = listOf(TavoFailedItem("Cora", TavoItemKind.Character, TavoItemFailure.Damaged)),
    )
    runComposeUiTest {
      val phoneWidth = 320.dp
      setResult(report, WidthClass.Compact, width = phoneWidth)
      val viewport = segmentsViewport()
      val startGutter = segments().getUnclippedBoundsInRoot().left - viewport.left
      assertEquals(phoneWidth, viewport.width)
      assertTrue(startGutter > 0.dp, "the segments touch the screen's edge")
      onNodeWithText("Failed 1").performClick()
      waitForIdle()
      assertEquals(startGutter, viewport.right - segments().getBoundsInRoot().right, "scrolled to the end")
    }
    runComposeUiTest {
      val paneWidth = 1000.dp
      val detailColumnInset = (paneWidth - DetailMaxWidth) / 2
      setResult(report, WidthClass.Expanded, width = paneWidth, detailColumnInset = detailColumnInset)
      val viewport = segmentsViewport()
      val track = segments().getUnclippedBoundsInRoot()
      assertEquals(paneWidth, viewport.width)
      assertTrue(track.left - viewport.left > detailColumnInset, "the segments $track start outside the column")
      assertEvenGutters(viewport, track, "the segments")
    }
  }

  private fun ComposeUiTest.segmentsViewport() =
    onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).getUnclippedBoundsInRoot()

  private fun ComposeUiTest.segments() = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))

  private fun ComposeUiTest.named(label: String) = label to onNodeWithText(label).getUnclippedBoundsInRoot()

  private fun assertPartsAndRowsFollowEachOther(widthClass: WidthClass) {
    val importedReport = TavoBackupImportReport(
      imported = listOf(
        TavoImportedItem("Alba", TavoItemKind.Persona, Uuid.random(), TavoImportedDetail.New),
        TavoImportedItem("Bram", TavoItemKind.Persona, Uuid.random(), TavoImportedDetail.New),
        TavoImportedItem("Aria", TavoItemKind.Chat, Uuid.random(), TavoImportedDetail.ChatMessages(4)),
        TavoImportedItem("Cora", TavoItemKind.Chat, Uuid.random(), TavoImportedDetail.ChatMessages(7)),
      ),
      skipped = emptyList(),
      failed = emptyList(),
    )
    runComposeUiTest {
      setResult(importedReport, widthClass)
      assertStacked(
        named("rows.tbk · 4 imported · 0 skipped · 0 failed"),
        "the segments" to segments().getUnclippedBoundsInRoot(),
        "the button" to onNode(hasText("Import another backup") and hasClickAction()).touchBounds(),
        named("Personas · 2"),
        named("Alba"),
        named("Bram"),
        named("Chats · 2"),
        named("Chat with Aria"),
        named("Chat with Cora"),
      )
    }
  }

  private fun assertWrappedExplanationPushesTheNextRowDown(widthClass: WidthClass, wrapWidth: Dp) {
    val wrappedReport = TavoBackupImportReport(
      imported = emptyList(),
      skipped = emptyList(),
      failed = listOf(
        TavoFailedItem("First", TavoItemKind.Character, TavoItemFailure.Damaged),
        TavoFailedItem("Second", TavoItemKind.Character, TavoItemFailure.Damaged),
      ),
    )
    runComposeUiTest {
      setResult(wrappedReport, widthClass, fileName = "wrapped.tbk", width = wrapWidth)
      val explanation = text(Res.string.tavo_fail_damaged)
      assertTrue(textLayoutOf(explanation).lineCount > 1, "$widthClass must wrap the explanation at $wrapWidth")
      val firstExplanation = onAllNodesWithText(explanation, useUnmergedTree = true).onFirst()
      assertStacked(
        named("First"),
        "the first explanation" to firstExplanation.getUnclippedBoundsInRoot(),
        named("Second"),
      )
    }
  }

  private fun ComposeUiTest.setTavoImport(
    state: TavoBackupImportState,
    widthClass: WidthClass = WidthClass.Compact,
    width: Dp? = null,
    detailColumnInset: Dp = 0.dp,
  ) {
    setContent {
      GlorianaTheme(widthClass) {
        CompositionLocalProvider(LocalDetailColumnInset provides detailColumnInset) {
          val content: @Composable () -> Unit = {
            TavoImportContent(
              state = TavoImportUiState(
                importState = state,
                backgroundRefused = false,
                otherImportRunning = false,
              ),
              onBack = {},
              onPickFile = {},
              onAnswer = {},
            )
          }
          if (width == null) content() else Box(Modifier.width(width)) { content() }
        }
      }
    }
  }

  private fun ComposeUiTest.setResult(
    report: TavoBackupImportReport,
    widthClass: WidthClass = WidthClass.Compact,
    fileName: String = "rows.tbk",
    width: Dp? = null,
    detailColumnInset: Dp = 0.dp,
  ) = setTavoImport(
    ImportTaskState.Finished(fileName, Unit, ImportOutcome.Completed(report)),
    widthClass,
    width,
    detailColumnInset,
  )

  private fun assertFileFailure(coordinator: TavoImportCoordinator, file: Path, expectedText: String) {
    runComposeUiTest {
      assertTrue(coordinator.start(DesktopPickedFile(file)))
      waitUntil(timeoutMillis = WAIT_MILLIS) { coordinator.state.value is ImportTaskState.Finished }
    }
    assertStateFailure(coordinator.state.value, expectedText, "Choose another file")
  }

  private fun assertStateFailure(state: TavoBackupImportState, vararg expectedSubstrings: String) = runComposeUiTest {
    setTavoImport(state)
    onNodeWithText("Tavo backup not imported").assertIsDisplayed()
    expectedSubstrings.forEach { expected -> onNodeWithText(expected, substring = true).assertIsDisplayed() }
  }
}

private fun backupInfo(appVersion: String, databaseFormat: Int): ByteArray = """
  app_version: $appVersion
  database_format: $databaseFormat
  minimum_restore_version: $appVersion

""".trimIndent().encodeToByteArray()

private fun writeSyntheticBackup(path: Path, cardNames: List<String>): Path {
  ZipOutputStream(path.outputStream()).use { zip ->
    zip.putNextEntry(ZipEntry("backup_info.txt"))
    zip.write(backupInfo(appVersion = "1.15.0", databaseFormat = 2))
    zip.closeEntry()
    cardNames.forEach { name ->
      zip.putNextEntry(ZipEntry("CharacterCards/$name.json"))
      val json = """{"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"$name","description":"Desc"}}"""
      zip.write(json.encodeToByteArray())
      zip.closeEntry()
    }
  }
  return path
}

private fun writeNewerBackup(path: Path): Path {
  ZipOutputStream(path.outputStream()).use { zip ->
    zip.putNextEntry(ZipEntry("backup_info.txt"))
    zip.write(backupInfo(appVersion = "2.0.0", databaseFormat = 99))
    zip.closeEntry()
  }
  return path
}

private fun writePlainZip(path: Path): Path {
  ZipOutputStream(path.outputStream()).use { zip ->
    zip.putNextEntry(ZipEntry("readme.txt"))
    zip.write("hello".encodeToByteArray())
    zip.closeEntry()
  }
  return path
}
