package dev.marzahn.gloriana.ui.settings

import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.logic.summary.SummaryConnection
import dev.marzahn.gloriana.logic.summary.SummarySettingsSave
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsSummariesOnDeleteTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private suspend fun CoroutineScope.summariesByRow(library: LiveLibrary): Map<String, SummariesOnDelete> {
    val settings = library.koin.get<SettingsViewModel>()
    launch(Dispatchers.Main) { settings.state.collect {} }
    val loaded = withTimeout(WAIT_MILLIS) {
      settings.state.first { it.connections is ConnectionsList.Loaded }.connections as ConnectionsList.Loaded
    }
    return loaded.rows.associate { it.name to it.summaries }
  }

  @Test
  fun eachRowsDeleteQuestionSaysWhatHappensToTheSummaryConnection() = LiveLibrary.use { library ->
    runBlocking {
      library.created("Home")
      val work = library.created("Work")
      val store = library.koin.get<SummarySettingsStore>()
      assertEquals(
        SummarySettingsSave.Saved,
        store.save(store.current().copy(summaryConnection = SummaryConnection.Chosen(work.id))),
      )

      assertEquals(
        mapOf("Home" to SummariesOnDelete.Unaffected, "Work" to SummariesOnDelete.MoveToDefault("Home")),
        summariesByRow(library),
      )
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun summariesOnCurrentChatStayThereWhicheverRowGoes() = LiveLibrary.use { library ->
    runBlocking {
      library.created("Home")
      library.created("Work")

      assertEquals(
        mapOf("Home" to SummariesOnDelete.StayOnCurrentChat, "Work" to SummariesOnDelete.StayOnCurrentChat),
        summariesByRow(library),
      )
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun anUnreadableSummarySettingLeavesEveryRowWithoutASummaryLine() = LiveLibrary.use { library ->
    runBlocking {
      library.created("Home")
      library.created("Work")
      library.summaryChoiceUnreadable = true

      assertEquals(
        mapOf("Home" to SummariesOnDelete.Unaffected, "Work" to SummariesOnDelete.Unaffected),
        summariesByRow(library),
      )
      coroutineContext.cancelChildren()
    }
  }
}
