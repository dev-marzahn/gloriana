package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.files.InMemoryPickedFile
import dev.marzahn.gloriana.logic.regexscripts.import.RegexZipSkipReason
import dev.marzahn.gloriana.logic.regexscripts.import.SkippedRegexZipEntry
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.ui.files.ActiveImports
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SCRIPT = """{"scriptName": "Tides", "findRegex": "/tide/g", "replaceString": "wave"}"""
private const val ENTRIES_OVER_THE_LIMIT = 10_001

class RegexSetImportsTest {
  private class Imports(library: LiveLibrary) {
    val regexSetImports: RegexSetImports = library.koin.get()
    val activeImports: ActiveImports = library.koin.get()
    val sessions: RegexSetSessions = library.koin.get()
    val repository: RegexSetRepository = library.koin.get()

    fun import(vararg entries: Pair<String, String>) {
      regexSetImports.start(InMemoryPickedFile("Harbour.zip", zipOf(*entries)))
      runBlocking { activeImports.anyRunning().first { running -> !running } }
    }

    fun storedSets(): List<RegexSet> = runBlocking { repository.all() }

    fun failure(): RegexImportFailureKind? = regexSetImports.state.value.failure?.kind
  }

  private fun withImports(block: Imports.() -> Unit) = LiveLibrary.use { Imports(it).block() }

  @Test
  fun aSetFromAZipWithAnUnsafeFileKeepsThatFileAndItsReasonForItsPage() = withImports {
    import("../escape.json" to SCRIPT, "tides.json" to SCRIPT)

    val set = storedSets().single()
    assertEquals(listOf("Tides"), set.scripts.map { it.scriptName })
    assertEquals(
      listOf(SkippedRegexZipEntry("../escape.json", RegexZipSkipReason.Unsafe)),
      sessions.current(EditedRegexSet.Stored(set.id)).skippedImportFiles,
    )
  }

  @Test
  fun aZipWithNothingToImportSaysWhyUnlessItOnlyHeldOtherFiles() = withImports {
    import("notes.txt" to "Six bells.")
    assertEquals(RegexImportFailureKind.NoValidScripts, failure())

    import("notes.txt" to "Six bells.", "../escape.json" to SCRIPT)
    assertEquals(
      RegexImportFailureKind.NoneImported(
        listOf(
          SkippedRegexZipEntry("notes.txt", RegexZipSkipReason.NotARegexScript),
          SkippedRegexZipEntry("../escape.json", RegexZipSkipReason.Unsafe),
        ),
      ),
      failure(),
    )
    assertEquals(emptyList(), storedSets())
  }

  @Test
  fun aZipWithTooManyEntriesIsRefusedWhole() = withImports {
    import(*Array(ENTRIES_OVER_THE_LIMIT) { "$it.json" to SCRIPT })

    assertEquals(RegexImportFailureKind.Unsafe, failure())
    assertEquals(emptyList(), storedSets())
  }
}

private fun zipOf(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
  ZipOutputStream(out).use { zip ->
    entries.forEach { (name, text) ->
      zip.putNextEntry(ZipEntry(name))
      zip.write(text.encodeToByteArray())
    }
  }
}.toByteArray()
