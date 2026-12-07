package dev.marzahn.gloriana.logic.connection

import dev.marzahn.gloriana.logic.summary.SummaryConnection
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsSave
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class SummariesOnDeleteTest {
  @TempDir
  lateinit var directory: Path

  private suspend fun ConnectionLibrary.choose(connection: SummaryConnection) =
    assertEquals(SummarySettingsSave.Saved, summarySettings.save(SummarySettings(summaryConnection = connection)))

  private suspend fun ConnectionLibrary.onDelete(id: Uuid) = repository.summaryConnectionUse().first().onDelete(id)

  @Test
  fun summarySettingsConnectionMovesToTheDefaultByNameAsTheDeleteThenDoes() = runTest {
    ConnectionLibrary(directory).use { library ->
      val first = library.created(draft(name = "First"))
      val second = library.created(draft(name = "Second"))
      library.choose(SummaryConnection.Chosen(second.id))

      assertEquals(SummariesOnDelete.MoveToDefault("First"), library.onDelete(second.id))
      assertEquals(SummariesOnDelete.Unaffected, library.onDelete(first.id))

      library.repository.delete(second.id)
      assertEquals(SummaryConnection.Chosen(first.id), library.summarySettings.current().summaryConnection)
    }
  }

  @Test
  fun summarySettingsConnectionWithNoOtherDefaultMovesToCurrentChatAsTheDeleteThenDoes() = runTest {
    ConnectionLibrary(directory).use { library ->
      val first = library.created(draft(name = "First"))
      val second = library.created(draft(name = "Second"))
      library.choose(SummaryConnection.Chosen(first.id))

      assertEquals(SummariesOnDelete.MoveToCurrentChat, library.onDelete(first.id))

      library.default.leaving(first.id)
      library.choose(SummaryConnection.Chosen(second.id))
      assertEquals(SummariesOnDelete.MoveToCurrentChat, library.onDelete(second.id))

      library.repository.delete(second.id)
      assertEquals(SummaryConnection.CurrentChat, library.summarySettings.current().summaryConnection)
    }
  }

  @Test
  fun summariesOnCurrentChatStayThereWhicheverConnectionGoes() = runTest {
    ConnectionLibrary(directory).use { library ->
      val first = library.created(draft(name = "First"))
      val second = library.created(draft(name = "Second"))

      assertEquals(SummariesOnDelete.StayOnCurrentChat, library.onDelete(first.id))
      assertEquals(SummariesOnDelete.StayOnCurrentChat, library.onDelete(second.id))
    }
  }

  @Test
  fun theDefaultsNameFollowsARename() = runTest {
    ConnectionLibrary(directory).use { library ->
      val first = library.created(draft(name = "First"))
      val second = library.created(draft(name = "Second"))
      library.choose(SummaryConnection.Chosen(second.id))

      library.repository.update(first.id, draft(name = "Home"))

      assertEquals(SummariesOnDelete.MoveToDefault("Home"), library.onDelete(second.id))
    }
  }
}
