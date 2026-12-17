package dev.marzahn.gloriana.logic.settings

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.settings.storage.LibrarySettingEntity
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val PATIENCE_MILLIS = 5_000L

class StartTabsTest {
  @TempDir
  lateinit var directory: Path

  private val lastTabFile get() = LastTabFile { directory }
  private val recorded = MutableStateFlow<Tab?>(null)
  private val observedStore = object : LastTabStore {
    override fun read(): Tab? = lastTabFile.read()

    override fun record(tab: Tab) {
      lastTabFile.record(tab)
      recorded.value = tab
    }
  }

  @Test
  fun aFreshInstallOpensOnChatsWithTheLastTabUsedChosen() = runBlocking {
    launched { tabs ->
      assertEquals(Tab.Chats, tabs.opening())
      assertEquals(StartTab.LastTabUsed, tabs.choice.first())
    }
  }

  @Test
  fun theNextLaunchOpensOnTheTabLastShown() = runBlocking {
    launched { tabs ->
      tabs.recordShown(Tab.Library)
      tabs.recordShown(Tab.Settings)
      awaitRecorded(Tab.Settings)
    }

    launched { tabs -> assertEquals(Tab.Settings, tabs.opening()) }
  }

  @Test
  fun eachLaunchInOneProcessReadsTheStartTabAgain() = runBlocking {
    launched { tabs ->
      tabs.recordShown(Tab.Library)
      awaitRecorded(Tab.Library)
      assertEquals(Tab.Library, tabs.opening())

      tabs.recordShown(Tab.Chats)
      awaitRecorded(Tab.Chats)
      assertEquals(Tab.Chats, tabs.opening())

      assertNull(tabs.choose(StartTab.Fixed(Tab.Settings)))
      assertEquals(Tab.Settings, tabs.opening())
    }
  }

  @Test
  fun eachFixedChoiceOverridesTheLastTabUsedAndKeepsRecordingIt() = runBlocking {
    lastTabFile.record(Tab.Settings)
    for (tab in Tab.entries) {
      val fixed = StartTab.Fixed(tab)
      launched { tabs -> assertNull(tabs.choose(fixed)) }
      launched { tabs ->
        assertEquals(tab, tabs.opening())
        assertEquals(fixed, tabs.choice.first())
      }
    }

    launched { tabs ->
      tabs.recordShown(Tab.Library)
      awaitRecorded(Tab.Library)
      tabs.choose(StartTab.LastTabUsed)
    }
    launched { tabs -> assertEquals(Tab.Library, tabs.opening()) }
  }

  @Test
  fun aRecordedTabThatNamesNoTabOpensOnChats() = runBlocking {
    Files.createDirectories(directory.resolve("device"))
    Files.writeString(directory.resolve("device/last-tab"), "inbox")

    launched { tabs -> assertEquals(Tab.Chats, tabs.opening()) }
  }

  @Test
  fun aStoredChoiceFromANewerBuildReadsAsTheLastTabUsed() = runBlocking {
    lastTabFile.record(Tab.Library)
    withDatabase { database -> database.librarySettingDao().upsert(LibrarySettingEntity("startTab", "\"inbox\"", 1)) }

    launched { tabs ->
      assertEquals(Tab.Library, tabs.opening())
      assertEquals(StartTab.LastTabUsed, tabs.choice.first())
    }
  }

  @Test
  fun aShownTabThatCantBeRecordedIsDroppedAndChangesNothingElse() = runBlocking {
    val firstRecordFailed = CompletableDeferred<Unit>()
    val failingOnce = object : LastTabStore {
      override fun read(): Tab = throw IOException("unreadable")

      override fun record(tab: Tab) {
        if (firstRecordFailed.complete(Unit)) throw IOException("No space left on device")
        observedStore.record(tab)
      }
    }
    launched(failingOnce) { tabs ->
      assertEquals(Tab.Chats, tabs.opening())
      tabs.recordShown(Tab.Library)
      withTimeout(PATIENCE_MILLIS) { firstRecordFailed.await() }
      assertNull(tabs.choose(StartTab.Fixed(Tab.Library)))
      assertEquals(Tab.Library, tabs.opening())

      tabs.recordShown(Tab.Settings)
      awaitRecorded(Tab.Settings)
    }
  }

  private suspend fun withDatabase(use: suspend (GlorianaDatabase) -> Unit) {
    val database = guardedGlorianaDatabase(directory)
    try {
      use(database)
    } finally {
      database.close()
    }
  }

  private suspend fun launched(store: LastTabStore = observedStore, use: suspend (StartTabs) -> Unit) {
    val failures = mutableListOf<Throwable>()
    val scope = ApplicationScope { failures += it }
    withDatabase { database ->
      try {
        use(StartTabs(LibrarySettings(database, UpdatedAtClock(TestClock(epochMillis = 1_000))), store, scope))
      } finally {
        scope.stopBeforeItsDatabaseCloses()
      }
    }
    assertEquals(emptyList(), failures)
  }

  private suspend fun awaitRecorded(tab: Tab) = withTimeout(PATIENCE_MILLIS) {
    recorded.first { it == tab }
  }
}
