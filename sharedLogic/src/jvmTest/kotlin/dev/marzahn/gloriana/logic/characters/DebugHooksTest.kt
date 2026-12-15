package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetSwitch
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.debug.DebugHooks
import dev.marzahn.gloriana.logic.debug.DebugHooksConfig
import dev.marzahn.gloriana.logic.debug.FaultAction
import dev.marzahn.gloriana.logic.janitor.JanitorDebugSetting
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DebugHooksTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aDebuggableBuildFailsTheWriteAtTheConfiguredFaultPoint() = runTest {
    writeHooks("fault.characters.DeleteRowRemoved=fail")
    val hooks = DebugHooks(LibraryDirectory { directory.resolve("library") }, { true })
    CharacterLibrary(directory.resolve("library"), faults = hooks).use { library ->
      val tamsin = library.importedCharacter(ImporterCorpus.charx)

      assertEquals(DeleteResult.Failed, library.deletes.delete(tamsin.id, ChatsOfDeletedCharacter.Keep))
      assertEquals(tamsin, library.character(tamsin.id))
    }
  }

  @Test
  fun aReleaseBuildIgnoresTheHooksFile() = runTest {
    writeHooks("fault.characters.DeleteRowRemoved=fail", "assets.purge.now=on")
    val debugHooks = DebugHooks(LibraryDirectory { directory.resolve("library") }, { false })
    CharacterLibrary(directory.resolve("library"), faults = debugHooks).use { library ->
      val tamsin = library.importedCharacter(ImporterCorpus.charx)

      assertEquals(DeleteResult.Deleted, library.deletes.delete(tamsin.id, ChatsOfDeletedCharacter.Keep))
      assertFalse(debugHooks.isOn(AssetSwitch.PurgeNow))
    }
  }

  @Test
  fun aHeldFileShowsAsImportingUntilItIsReleased() = runTest {
    writeHooks("characters.import.hold=on")
    val hold = DebugImportHold(DebugHooks(LibraryDirectory { directory.resolve("library") }, { true }))
    CharacterLibrary(directory.resolve("library"), hold = hold).use { library ->
      val statuses = mutableListOf<FileImportStatus>()
      val pick = async {
        library.repository.import(listOf(ImporterCorpus.ccv1Json), { error("asked") }) { _, status ->
          statuses += status
        }
      }
      while (FileImportStatus.Importing !in statuses) kotlinx.coroutines.yield()

      assertEquals(emptyList(), library.list())
      Files.createFile(directory.resolve("library").resolve("debug").resolve("release-import"))
      val result = pick.await().single()

      assertTrue(result is FileImportResult.Imported)
    }
  }

  @Test
  fun parsesHooksPropertiesIntoATypedConfig() {
    val properties = Properties().apply {
      setProperty("fault.characters.DeleteRowRemoved", "fail")
      setProperty("fault.characters.InsertRowWritten", "kill")
      setProperty("fault.characters.Ignored", "unknown")
      setProperty("assets.purge.now", "on")
      setProperty("janitor.api.baseUrl", "http://127.0.0.1:8080")
      setProperty("blank.setting", "   ")
    }

    val config = DebugHooksConfig.parse(properties)

    assertEquals(
      mapOf(
        "characters.DeleteRowRemoved" to FaultAction.Fail,
        "characters.InsertRowWritten" to FaultAction.Kill,
      ),
      config.faults,
    )
    assertEquals(setOf("assets.purge.now"), config.switches)
    assertEquals(
      mapOf(
        "assets.purge.now" to "on",
        "janitor.api.baseUrl" to "http://127.0.0.1:8080",
      ),
      config.settings,
    )
  }

  @Test
  fun picksUpRewrittenHooksWithSameSizeAndTimestamp() {
    val setting = JanitorDebugSetting.ApiBaseUrl
    writeHooks("${setting.key}=http://127.0.0.1:8081")
    val file = directory.resolve("library").resolve("debug").resolve("hooks.properties")
    val fixedTime = FileTime.fromMillis(1_000_000L)
    Files.setLastModifiedTime(file, fixedTime)
    val hooks = DebugHooks(LibraryDirectory { directory.resolve("library") }, { true })

    assertEquals("http://127.0.0.1:8081", hooks.string(setting))

    writeHooks("${setting.key}=http://127.0.0.1:8082")
    Files.setLastModifiedTime(file, fixedTime)

    assertEquals("http://127.0.0.1:8082", hooks.string(setting))
  }

  private fun writeHooks(vararg lines: String) {
    val hooks = directory.resolve("library").resolve("debug")
    Files.createDirectories(hooks)
    Files.write(hooks.resolve("hooks.properties"), lines.joinToString("\n").toByteArray())
  }
}
