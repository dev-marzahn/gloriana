package dev.marzahn.gloriana.logic.characters

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.logic.app.ChoosesFallbackLog
import dev.marzahn.gloriana.logic.app.FallbackLog
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.files.ExportWrite
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.OpenedSeekableFile
import org.junit.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AndroidCardFilesTest {
  private val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
  private val refusedWithoutPermission = Uri.parse("content://com.android.contacts/contacts/7")
  private val gone = Uri.parse("content://dev.marzahn.gloriana.gone/7")

  @Test
  fun aFileThatIsGoneIsUnavailableAndLeavesOneEntryPerOpening() {
    val file = AndroidPickedFile(resolver, gone)

    val opening = onlyEntryLeftBy { assertEquals(OpenedFile.Unavailable, file.open()) }
    val seekableOpening = onlyEntryLeftBy { assertEquals(OpenedSeekableFile.Unavailable, file.openSeekable()) }

    assertContains(opening, "FileNotFoundException")
    assertContains(seekableOpening, "FileNotFoundException")
  }

  @Test
  fun aNameThatCantBeReadFallsBackToTheAddressAndLeavesOneEntry() {
    val entry = onlyEntryLeftBy { assertEquals("7", AndroidPickedFile(resolver, refusedWithoutPermission).name) }

    assertContains(entry, "SecurityException")
  }

  @Test
  fun anIncompleteFileThatCantBeDeletedIsReportedAndLeavesOneEntry() {
    val entry = onlyEntryLeftBy {
      val write = AndroidExportDestination(resolver, gone).write {}

      assertTrue(assertIs<ExportWrite.Failed>(write).problem.incompleteFileLeft)
    }

    assertContains(entry, "deleteDocument")
  }
}

@OptIn(ChoosesFallbackLog::class)
private fun onlyEntryLeftBy(work: () -> Unit): String {
  val entries = mutableListOf<String>()
  val replaced = FallbackLog.replaceLog(ProblemLog { _, cause -> entries += cause.stackTraceToString() })
  try {
    work()
  } finally {
    FallbackLog.replaceLog(replaced)
  }
  return entries.single()
}
