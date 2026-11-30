package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.debug.FaultInjected
import dev.marzahn.gloriana.logic.debug.Faults
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals

class FaultPointTest {
  @TempDir
  lateinit var directory: Path

  @TestFactory
  fun aWriteThatFailsAtAnyFaultPointLeavesTheLibraryAsItWas() = CharacterWritePoint.entries.map { point ->
    DynamicTest.dynamicTest(point.name) {
      var armed = false
      val faults = Faults { reached -> if (armed && reached == point) throw FaultInjected(reached) }
      CharacterLibrary(Files.createTempDirectory(directory, point.name), faults = faults).use { library ->
        runTest {
          val tamsin = library.importedCharacter(ImporterCorpus.charx)
          val before = library.list() to library.database.tombstoneDao().all()
          armed = true

          val importFailed = FileImportResult.Failed(ImportFailure.CouldNotSave)
          val (expected, outcome) = when (point) {
            CharacterWritePoint.InsertRowWritten -> importFailed to library.importOne(ImporterCorpus.ccv1Json)
            CharacterWritePoint.UpdateChildrenRemoved, CharacterWritePoint.UpdateRowWritten ->
              importFailed to library.importOne(ImporterCorpus.charxUpdated, AlreadyInLibraryChoice.Update)
            CharacterWritePoint.PronounsRowWritten ->
              PronounSaveResult.Failed to library.repository.savePronouns(tamsin.id, Pronouns(subject = "she"))
            CharacterWritePoint.DeleteChildrenRemoved, CharacterWritePoint.DeleteRowRemoved ->
              DeleteResult.Failed to library.deletes.delete(tamsin.id, ChatsOfDeletedCharacter.Keep)
          }

          assertEquals<Any>(expected, outcome)
          assertEquals(before, library.list() to library.database.tombstoneDao().all())
          assertEquals(tamsin, library.character(tamsin.id))
        }
      }
    }
  }
}
