package dev.marzahn.gloriana.ui.bulkimport

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.bulkimport.DesktopPickedFolder
import dev.marzahn.gloriana.logic.bulkimport.QueuedSamplerOffer
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.Samplers
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.reportOrNull
import dev.marzahn.gloriana.logic.presets.PresetSamplers
import dev.marzahn.gloriana.logic.presets.SamplerOffer
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.files.FolderPicker
import dev.marzahn.gloriana.ui.files.FolderPickerFactory
import dev.marzahn.gloriana.ui.importing.ImportInterruption
import dev.marzahn.gloriana.ui.importing.interruption
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.presets.SamplerOfferPosition
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_import_folder
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.joinChildren
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.withIsolatedScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
class BulkImportReviewBlockersTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  @Test
  fun r1B1ConcurrentEnqueueAndOnPageShownDoesNotLoseOffer() = LiveLibrary.use { library ->
    library.created("Studio OpenAI")
    val alpha = QueuedSamplerOffer(Uuid.random(), "Alpha", PresetSamplers.of(Samplers(temperature = 1.1)))
    val beta = QueuedSamplerOffer(Uuid.random(), "Beta", PresetSamplers.of(Samplers(temperature = 1.3)))

    withIsolatedScope { queueScope ->
      val queue = BulkSamplerOfferQueue(
        connections = library.koin.get<ConnectionRepository>(),
        connectionLookup = library.koin.get<ConnectionLookup>(),
        offers = library.koin.get<SamplerOffer>(),
        messages = library.koin.get<AppMessages>(),
        scope = queueScope,
      )
      repeat(40) {
        queue.clear()
        queue.onPageShown(false)
        queueScope.joinChildren()
        assertEquals(BulkSamplerQueueState(), queue.currentState)
        listOf(
          async(Dispatchers.IO) { queue.enqueue(listOf(alpha, beta)) },
          async(Dispatchers.IO) { queue.onPageShown(true) },
          async(Dispatchers.IO) { queue.onPageShown(true) },
        ).awaitAll()
        queueScope.joinChildren()

        val firstState = queue.currentState
        assertEquals("Alpha", firstState.active?.presetName)
        assertEquals(SamplerOfferPosition(1, 2), firstState.position)
        assertTrue(firstState.hasMoreAfterActive)

        queue.decline()
        queueScope.joinChildren()
        val secondState = queue.currentState
        assertEquals("Beta", secondState.active?.presetName)
        assertEquals(SamplerOfferPosition(2, 2), secondState.position)
        assertEquals(false, secondState.hasMoreAfterActive)
      }
    }
  }

  @HeavyUi
  @Test
  fun r1B3DuplicateCharacterInLibraryFolderShowsSingleAlreadyInLibrarySheetOnExpandedWidth() =
    LiveLibrary.use { library ->
      val tempDir = Files.createTempDirectory("bulk-r1b3")
      try {
        val folderDir = tempDir.resolve("dup-folder").apply {
          createDirectories()
          resolve("alden.json").writeText(cardJson("Alden"))
        }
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
          waitFor(hasText("dup-folder imported"))

          onNodeWithText("Import another folder").performClick()
          waitFor(hasText("Import as a copy"))
          assertEquals(
            1,
            onAllNodes(hasText("Import as a copy")).fetchSemanticsNodes().size,
          )
          onNodeWithText("Import as a copy").performClick()
          waitUntil(timeoutMillis = WAIT_MILLIS) {
            onAllNodes(hasText("Import as a copy")).fetchSemanticsNodes().isEmpty()
          }
          assertNotNull(onNodeWithText("dup-folder imported").assertIsDisplayed())
        }
      } finally {
        tempDir.toFile().deleteRecursively()
      }
    }

  @Test
  fun r1B4ImportOutcomeReportOrNullAndInterruptionHandleAllCases() {
    val completed: ImportOutcome<Int, String> = ImportOutcome.Completed(3)
    val cut: ImportOutcome<Int, String> = ImportOutcome.Cut(2)
    val failed: ImportOutcome<Int, String> = ImportOutcome.Failed("boom")

    assertEquals(3, completed.reportOrNull())
    assertEquals(2, cut.reportOrNull())
    assertEquals(null, failed.reportOrNull())

    assertEquals(
      ImportInterruption.StorageRanOut(3),
      completed.interruption(timeoutCount = { 0 }, storageCount = { it }),
    )
    assertEquals(
      ImportInterruption.BackgroundTimedOut(2),
      cut.interruption(timeoutCount = { it }, storageCount = { 0 }),
    )
    assertEquals(ImportInterruption.None, failed.interruption(timeoutCount = { it }, storageCount = { it }))
  }
}

private fun cardJson(name: String): String =
  """{"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"$name","description":"Desc","first_mes":"Hi"}}"""
