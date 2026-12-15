package dev.marzahn.gloriana.ui.bulkimport

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportReport
import dev.marzahn.gloriana.logic.bulkimport.BulkImportState
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedDetail
import dev.marzahn.gloriana.logic.bulkimport.BulkImportedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkKindProgress
import dev.marzahn.gloriana.logic.bulkimport.BulkSkipReason
import dev.marzahn.gloriana.logic.bulkimport.BulkSkippedItem
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceKind
import dev.marzahn.gloriana.logic.bulkimport.DesktopPickedFolder
import dev.marzahn.gloriana.logic.bulkimport.FolderFile
import dev.marzahn.gloriana.logic.bulkimport.ListedFolder
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.importing.FailedItem
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.files.FilePicker
import dev.marzahn.gloriana.ui.files.FilePickerFactory
import dev.marzahn.gloriana.ui.files.FolderPicker
import dev.marzahn.gloriana.ui.files.FolderPickerFactory
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_import_folder
import dev.marzahn.gloriana.ui.resources.create_import_zip
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.sillytavern_import_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.testing.text
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.outputStream
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
class BulkImportUiTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  @Test
  fun d1ImportFolderFromCharactersCreateShowsProgressAndResult() = LiveLibrary.use { library ->
    val folderDir = Files.createTempDirectory("bulk-ui-folder")
    val release = CountDownLatch(1)
    try {
      folderDir.resolve("alden.json").writeText(cardJson("Alden"))
      folderDir.resolve("broken.json").writeText("{not json")
      val latchedFolder = object : PickedFolder {
        override val name: String = "MyCards"

        override fun listFiles(): ListedFolder {
          release.await()
          return DesktopPickedFolder(folderDir).listFiles()
        }
      }
      library.koin.declare<FolderPickerFactory>(
        FolderPickerFactory { onPick -> FolderPicker { onPick(latchedFolder) } },
      )
      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_library)
        waitFor(hasText(text(Res.string.create)))
        onNodeWithText(text(Res.string.create)).performClick()
        waitFor(hasText(text(Res.string.create_import_folder)))
        onNodeWithText(text(Res.string.create_import_folder)).performClick()

        waitFor(hasText("Importing a folder"))
        onNodeWithText("Reading MyCards…").assertIsDisplayed()

        release.countDown()
        waitFor(hasText("MyCards imported, with failures"))
        onNodeWithText("broken.json").assertIsDisplayed()
        onNodeWithText("Damaged: it can't be read as JSON.").assertIsDisplayed()

        onNodeWithText("Imported 1").performClick()
        waitFor(hasText("Alden"))
        assertTrue(onAllNodes(hasText("Alden")).fetchSemanticsNodes().size >= 2)
        onNodeWithText("Import another folder").assertIsDisplayed()
      }
      val characters = runBlocking { library.koin.get<CharacterRepository>().characters().first() }
      assertEquals(listOf("Alden"), characters.map { it.name })
    } finally {
      release.countDown()
      folderDir.toFile().deleteRecursively()
    }
  }

  @Test
  fun d1ImportZipFromCharactersCreateShowsProgressAndResult() = LiveLibrary.use { library ->
    val tempDir = Files.createTempDirectory("bulk-ui-zip")
    try {
      val zipPath = tempDir.resolve("bundle.zip")
      writeZip(zipPath, mapOf("bryn.json" to cardJson("Bryn").toByteArray()))
      var capturedChoice: FileChoice? = null
      library.koin.declare<FilePickerFactory>(
        FilePickerFactory { choice, onPick ->
          FilePicker {
            capturedChoice = choice
            onPick(listOf(DesktopPickedFile(zipPath)))
          }
        },
      )
      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_library)
        waitFor(hasText(text(Res.string.create)))
        onNodeWithText(text(Res.string.create)).performClick()
        waitFor(hasText(text(Res.string.create_import_zip)))
        onNodeWithText(text(Res.string.create_import_zip)).performClick()

        waitFor(hasText("bundle.zip imported"))
        assertTrue(onAllNodes(hasText("Bryn")).fetchSemanticsNodes().size >= 2)
        onNodeWithText("Import another zip").assertIsDisplayed()
      }
      val choice = assertNotNull(capturedChoice)
      assertEquals(listOf("zip"), choice.extensions)
      assertEquals(false, choice.several)
    } finally {
      tempDir.toFile().deleteRecursively()
    }
  }

  @Test
  fun d1ProgressAndResultContentRenderKindsSkippedAndFailedRows() = runComposeUiTest {
    val running: BulkImportState = ImportTaskState.Running(
      sourceName = "Pack",
      meta = BulkSourceKind.Zip,
      progress = TaskProgress(done = 3, of = 5),
      reading = false,
      kinds = listOf(
        BulkKindProgress(BulkItemKind.Character, done = 2, total = 2, active = false),
        BulkKindProgress(BulkItemKind.Preset, done = 1, total = 3, active = true),
      ),
    )
    setContent {
      GlorianaTheme(widthClass = WidthClass.Compact) {
        BulkImportContent(
          origin = BulkImportOrigin.Library,
          state = BulkImportUiState(importState = running),
          actions = BulkImportActions(),
        )
      }
    }
    onNodeWithText("Importing a zip").assertIsDisplayed()
    onNodeWithText("3 of 5 files").assertIsDisplayed()
    onNodeWithText("In this zip").assertIsDisplayed()
    onNodeWithText("Characters").assertIsDisplayed()
    onNodeWithText("2 of 2").assertIsDisplayed()
    onNodeWithText("Presets").assertIsDisplayed()
    onNodeWithText("1 of 3").assertIsDisplayed()
  }

  @Test
  fun d1ResultSegmentsSwitchBetweenFailedSkippedAndImported() = runComposeUiTest {
    val report = BulkImportReport(
      imported = listOf(
        BulkImportedItem("Alden", BulkItemKind.Character, Uuid.random(), BulkImportedDetail.New),
        BulkImportedItem("Trim", BulkItemKind.RegexSet, Uuid.random(), BulkImportedDetail.RegexSet(2)),
      ),
      skipped = listOf(
        BulkSkippedItem("Themes", BulkItemKind.Theme, BulkSkipReason.UnsupportedKind, count = 3),
      ),
      failed = listOf(
        FailedItem("notes/readme.txt", null, BulkFileFailure.NotSupported),
        FailedItem("bad.png", BulkItemKind.Character, BulkFileFailure.Damaged(DamagedAs.Png)),
      ),
    )
    val finished: BulkImportState = ImportTaskState.Finished(
      sourceName = "Mixed",
      meta = BulkSourceKind.Folder,
      outcome = ImportOutcome.Completed(report),
    )
    setContent {
      GlorianaTheme(widthClass = WidthClass.Compact) {
        BulkImportContent(
          origin = BulkImportOrigin.Library,
          state = BulkImportUiState(importState = finished),
          actions = BulkImportActions(),
        )
      }
    }
    onNodeWithText("Mixed imported, with failures").assertIsDisplayed()
    onNodeWithText("bad.png").assertIsDisplayed()
    onNodeWithText("Other files · 1").assertIsDisplayed()
    onNodeWithText("notes/readme.txt").assertIsDisplayed()

    onNodeWithText("Skipped 1").performClick()
    onNodeWithText("3 items · Gloriana has nothing like it.").assertIsDisplayed()

    onNodeWithText("Imported 2").performClick()
    onNodeWithText("Alden").assertIsDisplayed()
    onNodeWithText("2 replacements").assertIsDisplayed()
  }

  @Test
  fun d3ImportedPresetsWithSamplersQueueOffersAndCopyOrSkipRest() = LiveLibrary.use { library ->
    library.created("Studio OpenAI")
    val folderDir = Files.createTempDirectory("bulk-ui-presets")
    try {
      folderDir.resolve("Alpha.json").writeText(presetJson(temperature = 1.1))
      folderDir.resolve("Beta.json").writeText(presetJson(temperature = 1.3))
      library.koin.declare<FolderPickerFactory>(
        FolderPickerFactory { onPick -> FolderPicker { onPick(DesktopPickedFolder(folderDir)) } },
      )
      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_library)
        waitFor(hasText(text(Res.string.create)))
        onNodeWithText(text(Res.string.create)).performClick()
        waitFor(hasText(text(Res.string.create_import_folder)))
        onNodeWithText(text(Res.string.create_import_folder)).performClick()

        waitFor(hasText("Copy the samplers onto a Connection?"))
        onNodeWithText("1 of 2").assertIsDisplayed()
        onNodeWithText("Skip the rest").assertIsDisplayed()

        waitFor(hasText("Copy 1 value"))
        onNodeWithText("Copy 1 value").performClick()

        waitFor(hasText("2 of 2"))
        onNodeWithText("Don't copy").performClick()

        waitFor(hasText("Import another folder"))
        onNodeWithText("Imported 2").assertIsDisplayed()
      }
      val saved = library.connections().single()
      assertTrue(saved.fields.samplers.temperature in setOf(1.1, 1.3))
    } finally {
      folderDir.toFile().deleteRecursively()
    }
  }

  @Test
  fun d3PresetWithSamplersAndNoConnectionShowsDroppedNoteWithoutOffer() = LiveLibrary.use { library ->
    val folderDir = Files.createTempDirectory("bulk-ui-preset-no-conn")
    try {
      folderDir.resolve("Solo.json").writeText(presetJson(temperature = 1.2))
      library.koin.declare<FolderPickerFactory>(
        FolderPickerFactory { onPick -> FolderPicker { onPick(DesktopPickedFolder(folderDir)) } },
      )
      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_library)
        waitFor(hasText(text(Res.string.create)))
        onNodeWithText(text(Res.string.create)).performClick()
        waitFor(hasText(text(Res.string.create_import_folder)))
        onNodeWithText(text(Res.string.create_import_folder)).performClick()

        waitFor(hasText("Import another folder"))
        waitFor(hasText("Its samplers were dropped: there's no Connection to copy them onto."))
        assertTrue(
          onAllNodes(hasText("Copy the samplers onto a Connection?")).fetchSemanticsNodes().isEmpty(),
        )
      }
    } finally {
      folderDir.toFile().deleteRecursively()
    }
  }

  @Test
  fun d2SillyTavernDataDirectoryShowsKindsSkippedKindsAndFailures() = LiveLibrary.use { library ->
    val fixtureRoot = Path.of(
      checkNotNull(BulkImportUiTest::class.java.getResource("/importSearchFixtures/sillytavern-data")).toURI(),
    )
    val copyDir = Files.createTempDirectory("sillytavern-ui-fixture")
    try {
      fixtureRoot.toFile().copyRecursively(copyDir.toFile(), overwrite = true)
      copyDir.resolve("characters/Broken.png").writeText("not a png")
      library.koin.declare<FolderPickerFactory>(
        FolderPickerFactory { onPick -> FolderPicker { onPick(DesktopPickedFolder(copyDir)) } },
      )
      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_settings)
        waitFor(hasScrollToNodeAction())
        onAllNodes(hasScrollToNodeAction()).onFirst()
          .performScrollToNode(hasText(text(Res.string.sillytavern_import_title)))
        onNodeWithText(text(Res.string.sillytavern_import_title)).performClick()

        waitFor(hasText("Import another SillyTavern folder"))
        onNodeWithText("characters/Broken.png").assertIsDisplayed()

        onAllNodes(hasText("Skipped ", substring = true)).onFirst().performClick()
        waitFor(hasText("Saved in secrets.json. API keys aren't imported: add yours to a Connection."))
        onNodeWithText("Group chats aren't imported.").assertIsDisplayed()
        onAllNodes(hasScrollToNodeAction()).onLast()
          .performScrollToNode(hasText("Its Character, MissingCharacter, isn't in the folder."))
        onNodeWithText("Its Character, MissingCharacter, isn't in the folder.").assertIsDisplayed()

        onAllNodes(hasText("Imported ", substring = true)).onFirst().performClick()
        waitFor(hasText("Characters · 4"))
        onNodeWithText("Alden").assertIsDisplayed()
        onAllNodes(hasScrollToNodeAction()).onLast()
          .performScrollToNode(hasText("Chats · 3"))
        onNodeWithText("Chats · 3").assertIsDisplayed()
      }
    } finally {
      copyDir.toFile().deleteRecursively()
    }
  }

  @Test
  fun d2NonSillyTavernFolderFromSettingsShowsWholeFailure() = LiveLibrary.use { library ->
    val plainDir = Files.createTempDirectory("plain-folder")
    try {
      plainDir.resolve("alden.json").writeText(cardJson("Alden"))
      library.koin.declare<FolderPickerFactory>(
        FolderPickerFactory { onPick -> FolderPicker { onPick(DesktopPickedFolder(plainDir)) } },
      )
      runComposeUiTest {
        setContent { library.Show { App() } }
        tapDestination(Res.string.destination_settings)
        waitFor(hasScrollToNodeAction())
        onAllNodes(hasScrollToNodeAction()).onFirst()
          .performScrollToNode(hasText(text(Res.string.sillytavern_import_title)))
        onNodeWithText(text(Res.string.sillytavern_import_title)).performClick()

        waitFor(hasText("Choose another folder"))
        onNodeWithText(
          "isn't a SillyTavern data folder.",
          substring = true,
        ).assertIsDisplayed()
      }
    } finally {
      plainDir.toFile().deleteRecursively()
    }
  }
}

private fun cardJson(name: String): String =
  """{"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"$name","description":"Desc","first_mes":"Hi"}}"""

private fun presetJson(temperature: Double): String =
  """{"temperature":$temperature,"prompts":[{"identifier":"main","name":"Main","role":"system","content":"Hi","enabled":true}],"prompt_order":[{"character_id":100001,"order":[{"identifier":"main","enabled":true}]}]}"""

private fun writeZip(target: Path, entries: Map<String, ByteArray>) {
  ZipOutputStream(target.outputStream()).use { zip ->
    for ((name, bytes) in entries) {
      zip.putNextEntry(ZipEntry(name))
      zip.write(bytes)
      zip.closeEntry()
    }
  }
}
