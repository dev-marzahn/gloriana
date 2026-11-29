package dev.marzahn.gloriana.ui.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.settings.LastTabStore
import dev.marzahn.gloriana.logic.settings.StartTab
import dev.marzahn.gloriana.logic.settings.StartTabs
import dev.marzahn.gloriana.logic.settings.Tab
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.model_settings
import dev.marzahn.gloriana.ui.resources.model_settings_intro
import dev.marzahn.gloriana.ui.resources.setup_welcome_title
import dev.marzahn.gloriana.ui.setup.FirstSetup
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val WAIT_MILLIS = 10_000L
private const val POLL_MILLIS = 10L

@OptIn(ExperimentalTestApi::class)
class StartTabTest {
  private fun label(destination: Destination): String = runBlocking { getString(destination.label) }

  private fun tabItem(destination: Destination): SemanticsMatcher =
    hasContentDescription(label(destination)) and hasClickAction()

  private fun ComposeUiTest.awaitShown(destination: Destination) = waitUntil(timeoutMillis = WAIT_MILLIS) {
    onAllNodes(tabItem(destination) and isSelected()).fetchSemanticsNodes().isNotEmpty()
  }

  private fun ComposeUiTest.launchApp(library: LiveLibrary) = setContent { library.Show { App() } }

  private fun LiveLibrary.awaitRecorded(tab: Tab) = runBlocking {
    val store = koin.get<LastTabStore>()
    withTimeout(WAIT_MILLIS) { while (store.read() != tab) delay(POLL_MILLIS) }
  }

  private fun ComposeUiTest.awaitRecorded(library: LiveLibrary, tab: Tab) {
    val store = library.koin.get<LastTabStore>()
    waitUntil(timeoutMillis = WAIT_MILLIS) { store.read() == tab }
  }

  @Test
  fun aFreshLibraryOpensOnChatsThenOnTheTabLastShown() = LiveLibrary.use { library ->
    runComposeUiTest {
      launchApp(library)
      awaitShown(Destination.Chats)
      onAllNodes(tabItem(Destination.Settings)).onFirst().performClick()
      onAllNodes(tabItem(Destination.Library)).onFirst().performClick()
      awaitShown(Destination.Library)
    }
    library.awaitRecorded(Tab.Library)
    library.restart()

    runComposeUiTest {
      launchApp(library)
      awaitShown(Destination.Library)
    }
  }

  @Test
  fun eachFixedStartTabOverridesTheLastTabUsedAndIsRecordedAsUsed() = LiveLibrary.use { library ->
    for (fixed in Tab.entries) {
      val other = Tab.entries.first { it != fixed }
      library.koin.get<LastTabStore>().record(other)
      assertNull(runBlocking { library.koin.get<StartTabs>().choose(StartTab.Fixed(fixed)) })
      library.restart()

      runComposeUiTest {
        launchApp(library)
        awaitShown(Destination.of(fixed))
      }
      library.awaitRecorded(fixed)
    }
  }

  @Test
  fun theFixedTabALaunchOpenedOnIsWhereTheLastTabUsedReopens() = LiveLibrary.use { library ->
    assertNull(runBlocking { library.koin.get<StartTabs>().choose(StartTab.Fixed(Tab.Settings)) })
    library.restart()
    runComposeUiTest {
      launchApp(library)
      awaitShown(Destination.Settings)
      onAllNodes(tabItem(Destination.Library)).onFirst().performClick()
      awaitShown(Destination.Library)
    }
    library.awaitRecorded(Tab.Library)
    library.restart()

    runComposeUiTest {
      launchApp(library)
      awaitShown(Destination.Settings)
    }
    library.awaitRecorded(Tab.Settings)
    assertNull(runBlocking { library.koin.get<StartTabs>().choose(StartTab.LastTabUsed) })
    library.restart()

    runComposeUiTest {
      launchApp(library)
      awaitShown(Destination.Settings)
    }
  }

  @Test
  fun theStartTabIsShownAndRecordedOnlyOnceTheFirstSetupEnds() =LiveLibrary.use(firstSetupShown = true) { library ->
    runBlocking { library.koin.get<StartTabs>().choose(StartTab.Fixed(Tab.Library)) }
    library.restart()
    runComposeUiTest {
      launchApp(library)
      val welcome = runBlocking { getString(Res.string.setup_welcome_title) }
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(welcome)).fetchSemanticsNodes().isNotEmpty() }
      assertEquals(0, onAllNodes(tabItem(Destination.Library)).fetchSemanticsNodes().size)
      waitForIdle()
      assertNull(library.koin.get<LastTabStore>().read())

      runBlocking { library.koin.get<FirstSetup>().end().join() }
      awaitShown(Destination.Library)
      awaitRecorded(library, Tab.Library)
    }
  }

  @Test
  fun aLastTabThatCantBeReadOpensOnChatsWhichIsThenRecorded() = LiveLibrary.use { library ->
    val store = library.koin.get<LastTabStore>()
    store.record(Tab.Library)
    val lastTabFile = library.koin.get<LibraryDirectory>().path().resolve("device/last-tab").toFile()
    check(lastTabFile.setReadable(false))
    library.restart()

    runComposeUiTest {
      launchApp(library)
      awaitShown(Destination.Chats)
      waitUntil(timeoutMillis = WAIT_MILLIS) { runCatching { store.read() }.getOrNull() == Tab.Chats }
    }
  }

  @Test
  fun aRelaunchInTheSameProcessOpensOnTheStartTabAsItIsNow() = LiveLibrary.use { library ->
    runComposeUiTest {
      var activityAlive by mutableStateOf(true)
      setContent { if (activityAlive) library.Show { App() } }
      fun relaunch() {
        activityAlive = false
        waitForIdle()
        activityAlive = true
      }

      awaitShown(Destination.Chats)
      onAllNodes(tabItem(Destination.Library)).onFirst().performClick()
      awaitRecorded(library, Tab.Library)
      relaunch()
      awaitShown(Destination.Library)

      onAllNodes(tabItem(Destination.Chats)).onFirst().performClick()
      awaitRecorded(library, Tab.Chats)
      relaunch()
      awaitShown(Destination.Chats)

      assertNull(runBlocking { library.koin.get<StartTabs>().choose(StartTab.Fixed(Tab.Settings)) })
      relaunch()
      awaitShown(Destination.Settings)
    }
  }

  @Test
  fun aRestoredAppShowsTheTabAndPagesAsLeftNotTheStartTab() = LiveLibrary.use { library ->
    runBlocking { library.koin.get<StartTabs>().choose(StartTab.Fixed(Tab.Library)) }
    library.restart()
    runComposeUiTest {
      var registry by mutableStateOf(SaveableStateRegistry(null) { true })
      var processAlive by mutableStateOf(true)
      setContent {
        if (processAlive) {
          CompositionLocalProvider(LocalSaveableStateRegistry provides registry) { library.Show { App() } }
        }
      }
      awaitShown(Destination.Library)
      onAllNodes(tabItem(Destination.Settings)).onFirst().performClick()
      awaitShown(Destination.Settings)
      val modelSettings = runBlocking { getString(Res.string.model_settings) }
      onAllNodes(hasText(modelSettings) and hasClickAction()).onFirst().performClick()
      val pageIntro = runBlocking { getString(Res.string.model_settings_intro) }
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(pageIntro)).fetchSemanticsNodes().isNotEmpty() }

      val saved = registry.performSave()
      processAlive = false
      waitForIdle()
      registry = SaveableStateRegistry(saved) { true }
      processAlive = true

      awaitShown(Destination.Settings)
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(pageIntro)).fetchSemanticsNodes().isNotEmpty() }
    }
  }

  @Test
  fun theOpeningTabAndEveryChangeOfTheShownTabAreRecordedAndNothingElse() = runComposeUiTest {
    val recorded = mutableListOf<Tab>()
    var shown: ShellNavigator? = null
    setContent {
      val navigator = rememberShellNavigator(Destination.Library).also { shown = it }
      RecordShownTabs(navigator) { recorded += it }
    }
    waitForIdle()
    val navigator = checkNotNull(shown)
    assertEquals(listOf(Tab.Library), recorded)

    navigator.select(Destination.Settings)
    waitForIdle()
    navigator.select(Destination.Settings)
    waitForIdle()
    navigator.leaveToHome()
    waitForIdle()
    navigator.showLibraryKind(LibraryKind.Characters)
    waitForIdle()

    assertEquals(listOf(Tab.Library, Tab.Settings, Tab.Chats, Tab.Library), recorded)
  }
}
