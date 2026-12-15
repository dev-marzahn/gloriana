package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.bulkimport.BulkSourceEntry
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.fixtures.ImportSearchFixtures
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SillyTavernLayoutDetectionTest {
  private val directory: Path = Files.createTempDirectory("gloriana-st-layout")

  @AfterTest
  fun cleanUp() {
    directory.toFile().deleteRecursively()
  }

  private fun entry(relativePath: String, content: String = "{}"): BulkSourceEntry {
    val file = directory.resolve(relativePath)
    Files.createDirectories(file.parent)
    Files.writeString(file, content)
    return BulkSourceEntry(relativePath, DesktopPickedFile(file))
  }

  private fun walkEntries(root: Path): List<BulkSourceEntry> =
    root.toFile().walkTopDown()
      .filter { it.isFile }
      .map { file ->
        val relative = root.relativize(file.toPath()).toString().replace('\\', '/')
        BulkSourceEntry(relative, DesktopPickedFile(file.toPath()))
      }
      .toList()

  @Test
  fun detectsGeneratedSearchCorpusSillyTavernDataFolderWithoutCharacters() {
    val corpusDir = ImportSearchFixtures.searchCorpusSillyTavernDir()
    val layout = detectSillyTavernLayout(walkEntries(corpusDir))
    assertNotNull(layout)
    assertNotNull(layout.settingsFile)
    assertEquals(0, layout.characters.size)
    assertTrue(layout.worlds.isNotEmpty())
    assertTrue(layout.userAvatars.isNotEmpty())
  }

  @Test
  fun rejectsPlainFolderWithRootCardAndOnlySecondaryMarkers() {
    val layout = detectSillyTavernLayout(
      listOf(
        entry("worlds/a.json"),
        entry("OpenAI Settings/p.json"),
        entry("card.png"),
      ),
    )
    assertNull(layout)
  }

  @Test
  fun rejectsPlainFolderWithOnlyOneSillyTavernMarker() {
    assertNull(detectSillyTavernLayout(listOf(entry("worlds/only.json"))))
    assertNull(detectSillyTavernLayout(listOf(entry("settings.json"))))
    assertNull(detectSillyTavernLayout(listOf(entry("characters/alden.png"))))
  }
}
