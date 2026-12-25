package dev.marzahn.gloriana.logic.connection

import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private const val KEY = "sk-secret"
private const val HEADER_VALUE = "org-secret"

class FailedConnectionCausesTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun `a failed save leaves one entry without the key or header value its cause quotes`() = runTest {
    val quotingSecrets = Faults {
      if (it == ConnectionWritePoint.InsertRowWritten) error("refused $KEY $HEADER_VALUE")
    }
    ConnectionLibrary(directory, faults = quotingSecrets).use { library ->
      RecordedFallbacks().use { fallbacks ->
        val result = library.repository.create(
          draft(key = KeyInput.Entered(KEY), headers = listOf(HeaderDraft("X-Org", entered(HEADER_VALUE)))),
        )

        assertEquals(ConnectionSaveResult.Failed, result)
        val entry = fallbacks.entries.single()
        assertContains(entry, "IllegalStateException")
        assertFalse(KEY in entry)
        assertFalse(HEADER_VALUE in entry)
      }
    }
  }

  @Test
  fun `a save whose preparation can't read the Connections fails and leaves one entry`() =
    assertUnreadableConnectionsLeaveOneEntry(ConnectionSaveResult.Failed) { create(draft(name = "Second")) }

  @Test
  fun `a sampler change that can't read its Connection fails and leaves one entry`() =
    assertUnreadableConnectionsLeaveOneEntry(SamplersUpdateResult.Failed) { stored ->
      updateSamplers(stored.id) { Samplers(temperature = 0.7) }
    }

  @Test
  fun `a failed read of the Summary's Connection is unknown and leaves one entry`() =
    assertUnreadableConnectionsLeaveOneEntry(SummaryConnectionUse.Unknown) { summaryConnectionUse().first() }

  private fun <T> assertUnreadableConnectionsLeaveOneEntry(
    fallback: T,
    call: suspend ConnectionRepository.(Connection) -> T,
  ) = runTest {
    ConnectionLibrary(directory).use { library ->
      val stored = library.created(draft())
      library.database.useWriterConnection { it.execSQL("ALTER TABLE connections RENAME TO connections_away") }

      RecordedFallbacks().use { fallbacks ->
        assertEquals(fallback, library.repository.call(stored))
        assertContains(fallbacks.entries.single(), "SQLiteException")
      }
    }
  }
}
