package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.dismissByDrag
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.debug.DebugSetting
import dev.marzahn.gloriana.logic.debug.DebugSignal
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.janitor.JanitorDebugSetting
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.JanitorSessionLookup
import dev.marzahn.gloriana.logic.janitor.JanitorSessionProvider
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionStore
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.testing.LocalHttpStubServer
import dev.marzahn.gloriana.logic.testing.RecordedHttpRequest
import dev.marzahn.gloriana.logic.testing.StubHttpResponse
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInWebViewHost
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.all_characters
import dev.marzahn.gloriana.ui.resources.already_copy
import dev.marzahn.gloriana.ui.resources.already_title
import dev.marzahn.gloriana.ui.resources.already_update
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.create_janitor
import dev.marzahn.gloriana.ui.resources.janitor_cap_list
import dev.marzahn.gloriana.ui.resources.janitor_empty_following
import dev.marzahn.gloriana.ui.resources.janitor_error_host
import dev.marzahn.gloriana.ui.resources.janitor_error_keychain
import dev.marzahn.gloriana.ui.resources.janitor_error_keys_unreadable
import dev.marzahn.gloriana.ui.resources.janitor_error_more
import dev.marzahn.gloriana.ui.resources.janitor_error_offline
import dev.marzahn.gloriana.ui.resources.janitor_error_unreadable
import dev.marzahn.gloriana.ui.resources.janitor_first_page_end
import dev.marzahn.gloriana.ui.resources.janitor_import
import dev.marzahn.gloriana.ui.resources.janitor_import_failed_snack
import dev.marzahn.gloriana.ui.resources.janitor_import_failed_title
import dev.marzahn.gloriana.ui.resources.janitor_imported_snack
import dev.marzahn.gloriana.ui.resources.janitor_list_explore_all
import dev.marzahn.gloriana.ui.resources.janitor_list_following
import dev.marzahn.gloriana.ui.resources.janitor_list_popular
import dev.marzahn.gloriana.ui.resources.janitor_list_trending_24h
import dev.marzahn.gloriana.ui.resources.janitor_list_trending_week
import dev.marzahn.gloriana.ui.resources.janitor_preview_closed
import dev.marzahn.gloriana.ui.resources.janitor_preview_hidden
import dev.marzahn.gloriana.ui.resources.janitor_preview_private_lorebook
import dev.marzahn.gloriana.ui.resources.janitor_search_clear
import dev.marzahn.gloriana.ui.resources.janitor_search_empty
import dev.marzahn.gloriana.ui.resources.janitor_search_header
import dev.marzahn.gloriana.ui.resources.janitor_search_signed_out
import dev.marzahn.gloriana.ui.resources.janitor_session_ended_box
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_to_import
import dev.marzahn.gloriana.ui.resources.janitor_signed_in
import dev.marzahn.gloriana.ui.resources.janitor_signed_out
import dev.marzahn.gloriana.ui.resources.janitor_signed_out_box
import dev.marzahn.gloriana.ui.resources.janitor_title
import dev.marzahn.gloriana.ui.resources.janitor_updated_snack
import dev.marzahn.gloriana.ui.resources.library_empty
import dev.marzahn.gloriana.ui.resources.open
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.search_clear
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.MemoryKeychain
import dev.marzahn.gloriana.ui.testing.backTo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.Module
import org.koin.dsl.module
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 5_000L
private const val ONE_SECOND_MILLIS = 1_000L
private const val VALID_EXPIRES_AT = 4_102_444_800L
private const val HTML_CHECK_PAGE = "<!DOCTYPE html><html><body>Checking your browser...</body></html>"
private val SIGNED_IN = JanitorSessionLookup.SignedIn(JanitorSession("tok", VALID_EXPIRES_AT))

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class JanitorBrowseScreenTest {
  @Test
  fun createShowsFromJanitorAiAndSignedOutShowsFourListsAndFirstPageEnd() = runComposeUiTest {
    LocalHttpStubServer { req ->
      if (req.path == "/hampter/characters") {
        StubHttpResponse.json(pageJson(1, 2, 2, items = listOf(cardItem("c1", "Lyra", "Aria"))))
      } else {
        StubHttpResponse.json("""{"message":"not found"}""", status = 404)
      }
    }.use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { JanitorSessionLookup.SignedOut }) { library ->
        showLibrary(library)
        waitForText(getString(Res.string.library_empty))
        onNodeWithText(getString(Res.string.add)).performClick()
        waitForText(getString(Res.string.create_janitor))
        onNodeWithText(getString(Res.string.create_janitor)).assertIsDisplayed().performClick()
        waitForText("Lyra")

        onNodeWithText(getString(Res.string.janitor_title)).assertIsDisplayed()
        onNodeWithText(getString(Res.string.janitor_signed_out)).assertIsDisplayed()
        onNodeWithText(getString(Res.string.janitor_list_trending_24h)).assertIsDisplayed()
        onNodeWithText(getString(Res.string.janitor_list_trending_week)).performScrollTo().assertIsDisplayed()
        onNodeWithText(getString(Res.string.janitor_list_popular)).performScrollTo().assertIsDisplayed()
        onNodeWithText(getString(Res.string.janitor_list_explore_all)).performScrollTo().assertIsDisplayed()
        assertTrue(onAllNodesWithText(getString(Res.string.janitor_list_following)).fetchSemanticsNodes().isEmpty())
        onNodeWithText(getString(Res.string.janitor_search_signed_out)).assertIsDisplayed()
        onNodeWithText(getString(Res.string.janitor_signed_out_box)).assertIsDisplayed()
        onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        onNodeWithText(
          getString(Res.string.janitor_first_page_end, getString(Res.string.janitor_list_trending_24h)),
        ).assertIsDisplayed()
      }
    }
  }

  @Test
  fun signedInShowsFollowingAndPagingWithCap() = runComposeUiTest {
    var followingEmpty = false
    LocalHttpStubServer { req -> signedInFeedResponse(req, followingEmpty) }.use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { SIGNED_IN }) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")

        onNodeWithText(getString(Res.string.janitor_signed_in)).assertIsDisplayed()
        onNodeWithText(getString(Res.string.janitor_list_following)).performScrollTo().performClick()
        waitForText("Followed Star")

        followingEmpty = true
        onNodeWithText(getString(Res.string.janitor_list_popular)).performScrollTo().performClick()
        waitForText("Hero 1")
        onNode(hasScrollToIndexAction()).performScrollToIndex(5)
        waitForText("Page Two Hero")
        onNode(hasScrollToIndexAction()).performScrollToIndex(7)
        onNodeWithText(getString(Res.string.janitor_cap_list)).assertIsDisplayed()

        onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        onNodeWithText(getString(Res.string.janitor_list_following)).performScrollTo().performClick()
        waitForText(getString(Res.string.janitor_empty_following))
      }
    }
  }

  @Test
  fun signedInSearchMatchesNoResultsAndClear() = runComposeUiTest {
    LocalHttpStubServer { req -> signedInFeedResponse(req, followingEmpty = false) }.use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { SIGNED_IN }) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")

        onNode(hasSetTextAction()).performTextInput("dragon")
        onNode(hasSetTextAction()).performImeAction()
        waitForText("Ember Dragon")
        onNodeWithText(getString(Res.string.janitor_search_header, "dragon")).assertIsDisplayed()

        onNodeWithContentDescription(getString(Res.string.search_clear)).performClick()
        waitForText("Trending Lead")

        onNode(hasSetTextAction()).performTextInput("missing")
        onNode(hasSetTextAction()).performImeAction()
        waitForText(getString(Res.string.janitor_search_empty, "missing"))
        onNode(hasText(getString(Res.string.janitor_search_clear)) and hasClickAction())
          .assertIsDisplayed()
          .performClick()
        waitForText("Trending Lead")
      }
    }
  }

  @Test
  fun previewAndImportStoreCharacterAndDuplicateAsksCopyUpdateOrCancel() = runComposeUiTest {
    LocalHttpStubServer(::previewAndImportResponse).use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { SIGNED_IN }) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Sera")

        onNodeWithText("Sera").performClick()
        waitForText(getString(Res.string.janitor_preview_private_lorebook))
        onNodeWithText("A warm tavern keeper.").assertIsDisplayed()
        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        val importedSnack = getString(Res.string.janitor_imported_snack, "Sera")
        waitForText(importedSnack, timeoutMillis = ONE_SECOND_MILLIS)
        onNodeWithText(importedSnack).assertIsDisplayed()
        onNodeWithText(getString(Res.string.open)).assertIsDisplayed()
        assertEquals(1, characterCount(library))

        verifyDuplicateChoices(library)
      }
    }
  }

  @Test
  fun importOverOpenPreviewShowsNoteWithinOneSecondAndOpenOpensCharacterPage() = runComposeUiTest {
    LocalHttpStubServer(::previewAndImportResponse).use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { SIGNED_IN }) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Sera")

        onNodeWithText("Sera").performClick()
        waitForText(getString(Res.string.janitor_import))
        onNodeWithText(getString(Res.string.janitor_import)).performClick()

        val importedSnack = getString(Res.string.janitor_imported_snack, "Sera")
        waitForText(importedSnack, timeoutMillis = ONE_SECOND_MILLIS)
        onNodeWithText(importedSnack).assertIsDisplayed()
        onNodeWithText(getString(Res.string.open)).assertIsDisplayed().performClick()

        waitUntil(timeoutMillis = WAIT_MILLIS) {
          navigator.stack(Destination.Library).lastOrNull() is CharacterRoute
        }
        val expectedId = runBlocking { library.koin.get<CharacterRepository>().characters().first().single().id }
        assertEquals(CharacterRoute(expectedId), navigator.stack(Destination.Library).last())
        assertTrue(JanitorBrowseRoute in navigator.stack(Destination.Library))
      }
    }
  }

  @Test
  fun twoImportsShowEachNameInOrderAndLeavingShowsNoStaleNote() = runComposeUiTest {
    LocalHttpStubServer(::twoCardsImportResponse).use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { SIGNED_IN }) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Followed Character One")

        val firstSnack = getString(Res.string.janitor_imported_snack, "Followed Character One")
        val secondSnack = getString(Res.string.janitor_imported_snack, "Followed Character Two")

        onNodeWithText("Followed Character One").performClick()
        waitForText(getString(Res.string.janitor_import))
        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        waitForText(firstSnack, timeoutMillis = ONE_SECOND_MILLIS)
        onNodeWithText(firstSnack).assertIsDisplayed()
        onNodeWithText(getString(Res.string.open)).assertIsDisplayed()

        dismissByDrag(onNodeWithText("First card description."), 760.dp)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodesWithText(firstSnack).fetchSemanticsNodes().isEmpty()
        }

        onNodeWithText("Followed Character Two").performClick()
        waitForText(getString(Res.string.janitor_import))
        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        waitForText(secondSnack, timeoutMillis = ONE_SECOND_MILLIS)
        onNodeWithText(secondSnack).assertIsDisplayed()
        assertTrue(onAllNodesWithText(firstSnack).fetchSemanticsNodes().isEmpty())

        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        waitForText(getString(Res.string.already_title, "Followed Character Two"))
        onNodeWithText(getString(Res.string.already_copy)).performClick()
        waitUntil(timeoutMillis = WAIT_MILLIS) { characterCount(library) == 3 }
        waitForText(secondSnack, timeoutMillis = ONE_SECOND_MILLIS)
        onNodeWithText(secondSnack).assertIsDisplayed()
        assertTrue(onAllNodesWithText(firstSnack).fetchSemanticsNodes().isEmpty())

        dismissByDrag(onNodeWithText("Second card description."), 760.dp)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodesWithText(secondSnack).fetchSemanticsNodes().isEmpty()
        }

        onNode(backTo(Res.string.all_characters)).performClick()
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          navigator.stack(Destination.Library).lastOrNull() != JanitorBrowseRoute
        }
        waitForIdle()
        assertTrue(onAllNodesWithText(firstSnack).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodesWithText(secondSnack).fetchSemanticsNodes().isEmpty())
      }
    }
  }

  @Test
  fun previewClosedImportShowsNoteOverBrowseScreenAndLeavingClearsIt() = runComposeUiTest {
    val holdImport = AtomicBoolean(false)
    val importStarted = CountDownLatch(1)
    val releaseImport = CountDownLatch(1)
    LocalHttpStubServer { req ->
      if (holdImport.get() && req.path == "/hampter/characters/pub-1" && req.authorization != null) {
        importStarted.countDown()
        releaseImport.await(5, TimeUnit.SECONDS)
      }
      previewAndImportResponse(req)
    }.use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { SIGNED_IN }) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Sera")

        onNodeWithText("Sera").performClick()
        waitForText("A warm tavern keeper.")
        holdImport.set(true)
        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        assertTrue(importStarted.await(5, TimeUnit.SECONDS))

        dismissByDrag(onNodeWithText("A warm tavern keeper."), 760.dp)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodesWithText("A warm tavern keeper.").fetchSemanticsNodes().isEmpty()
        }

        releaseImport.countDown()
        val importedSnack = getString(Res.string.janitor_imported_snack, "Sera")
        waitForText(importedSnack, timeoutMillis = ONE_SECOND_MILLIS)
        onNodeWithText(importedSnack).assertIsDisplayed()
        onNodeWithText(getString(Res.string.open)).assertIsDisplayed()

        onNode(backTo(Res.string.all_characters)).performClick()
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          navigator.stack(Destination.Library).lastOrNull() != JanitorBrowseRoute
        }
        waitForIdle()
        assertTrue(onAllNodesWithText(importedSnack).fetchSemanticsNodes().isEmpty())
      }
    }
  }

  @Test
  fun failedImportWithPreviewClosedShowsSnackbarWithOpenOverBrowseScreen() = runComposeUiTest {
    val holdImport = AtomicBoolean(false)
    val importStarted = CountDownLatch(1)
    val releaseImport = CountDownLatch(1)
    LocalHttpStubServer { req ->
      when {
        holdImport.get() && req.path == "/hampter/characters/pub-1" && req.authorization != null -> {
          importStarted.countDown()
          releaseImport.await(5, TimeUnit.SECONDS)
          StubHttpResponse.json("""{"message":"boom"}""", status = 500)
        }
        else -> previewAndImportResponse(req)
      }
    }.use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { SIGNED_IN }) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Sera")

        onNodeWithText("Sera").performClick()
        waitForText("A warm tavern keeper.")
        holdImport.set(true)
        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        assertTrue(importStarted.await(5, TimeUnit.SECONDS))

        dismissByDrag(onNodeWithText("A warm tavern keeper."), 760.dp)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodesWithText("A warm tavern keeper.").fetchSemanticsNodes().isEmpty()
        }

        releaseImport.countDown()
        val failedSnack = getString(Res.string.janitor_import_failed_snack, "Sera")
        waitForText(failedSnack)
        onNodeWithText(failedSnack).assertIsDisplayed()
        onNodeWithText(getString(Res.string.open)).assertIsDisplayed().performClick()

        val failedTitle = getString(Res.string.janitor_import_failed_title, "Sera")
        waitForText(failedTitle, substring = true)
        onNodeWithText(failedTitle, substring = true).assertIsDisplayed()
      }
    }
  }

  @Test
  fun previewShowsHiddenAllowedAndHiddenClosedStates() = runComposeUiTest {
    LocalHttpStubServer(::previewAndImportResponse).use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { SIGNED_IN }) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Veil")

        val hiddenText = getString(Res.string.janitor_preview_hidden)
        onNodeWithText("Veil").performClick()
        waitForText(hiddenText)
        onNodeWithText(getString(Res.string.janitor_import)).assertIsDisplayed()

        dismissByDrag(onNodeWithText(hiddenText), 760.dp)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodesWithText(hiddenText).fetchSemanticsNodes().isEmpty()
        }
        onNodeWithText("Vault").performClick()
        waitForText(getString(Res.string.janitor_preview_closed))
        assertTrue(onAllNodesWithText(getString(Res.string.janitor_import)).fetchSemanticsNodes().isEmpty())
      }
    }
  }

  @Test
  fun failureStatesShowExpectedNotesAndSessionEndSwitchesOffFollowing() = runComposeUiTest {
    var mode = "500"
    var session: JanitorSessionLookup = SIGNED_IN
    LocalHttpStubServer { req -> failureModeResponse(req, mode) }.use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { session }) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText(getString(Res.string.janitor_error_host, 500), substring = true)

        mode = "html"
        onNodeWithText(getString(Res.string.retry)).performClick()
        waitForText(getString(Res.string.janitor_error_unreadable), substring = true)

        session = JanitorSessionLookup.KeysUnavailable
        onNodeWithText(getString(Res.string.retry)).performClick()
        waitForText(getString(Res.string.janitor_error_keychain), substring = true)

        session = SIGNED_IN
        mode = "more-fail"
        onNodeWithText(getString(Res.string.retry)).performClick()
        waitForText("Row 1")
        val moreErrorText = getString(Res.string.janitor_error_more)
        onNode(hasScrollToIndexAction()).performScrollToIndex(5)
        waitUntil(timeoutMillis = WAIT_MILLIS) { server.recorded.any { it.query?.contains("page=2") == true } }
        waitForIdle()
        onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        waitForText(moreErrorText, substring = true)
        onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        onNodeWithText("Row 1").assertExists()

        mode = "import-fail"
        onNodeWithText("Row 1").performClick()
        waitForText(getString(Res.string.janitor_import))
        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        val failedTitle = getString(Res.string.janitor_import_failed_title, "Row 1")
        waitForText(failedTitle, substring = true)
        assertEquals(0, characterCount(library))

        mode = "401-following"
        val importLabel = getString(Res.string.janitor_import)
        dismissByDrag(onNodeWithText(failedTitle, substring = true), 760.dp)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodesWithText(importLabel).fetchSemanticsNodes().isEmpty()
        }
        onNodeWithText(getString(Res.string.janitor_list_following)).performScrollTo().performClick()
        waitForText(getString(Res.string.janitor_session_ended_box))
        assertTrue(onAllNodesWithText(getString(Res.string.janitor_list_following)).fetchSemanticsNodes().isEmpty())
      }
    }
  }

  @Test
  fun offlineAndDamagedKeysShowTheirNotes() = runComposeUiTest {
    val closedPortUrl = LocalHttpStubServer { StubHttpResponse.json("{}") }.use { it.baseUrl }
    LiveLibrary.use(extraModule = janitorModule(closedPortUrl) { JanitorSessionLookup.SignedOut }) { library ->
      val navigator = showLibrary(library)
      runOnIdle { navigator.openJanitorBrowse() }
      waitForText(getString(Res.string.janitor_error_offline), substring = true)
    }

    val keychain = MemoryKeychain()
    LiveLibrary.use(
      keychain = keychain,
      extraModule = janitorModule(closedPortUrl) { JanitorSessionLookup.KeysUnavailable },
    ) { library ->
      library.created("Conn", key = dev.marzahn.gloriana.logic.connection.KeyInput.Entered("k1"))
      keychain.write(keychain.accounts.single(), ByteArray(32))
      library.restart()
      runBlocking { library.koin.get<KeyVault>().prepare() }
      val navigator = showLibrary(library)
      runOnIdle { navigator.openJanitorBrowse() }
      waitForText(getString(Res.string.janitor_error_keys_unreadable), substring = true)
      assertTrue(onAllNodesWithText(getString(Res.string.retry)).fetchSemanticsNodes().isEmpty())
    }
  }

  @Test
  fun import401ThenSignInShowsImportAgain() = runComposeUiTest {
    var failImportWith401 = true
    val host = object : JanitorSignInWebViewHost {
      override val isSupported: Boolean = true

      @Composable
      override fun Content(
        loginUrl: String,
        apiBaseUrl: String,
        attempt: Int,
        onResult: (JanitorSignInResult) -> Unit,
        modifier: Modifier,
      ) {
        Button(
          onClick = {
            failImportWith401 = false
            onResult(JanitorSignInResult.SignedIn(JanitorSession("tok", VALID_EXPIRES_AT)))
          },
          modifier = modifier,
        ) {
          Text("Finish sign-in")
        }
      }
    }
    LocalHttpStubServer { req ->
      if (failImportWith401 && req.path == "/hampter/characters/pub-1" && req.authorization != null) {
        StubHttpResponse.json("""{"message":"unauthorized"}""", status = 401)
      } else {
        previewAndImportResponse(req)
      }
    }.use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl, webViewHost = host)) { library ->
        runBlocking { library.koin.get<JanitorSessionStore>().save(JanitorSession("tok", VALID_EXPIRES_AT)) }
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Sera")

        onNodeWithText("Sera").performClick()
        waitForText(getString(Res.string.janitor_import))
        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        waitForText(getString(Res.string.janitor_sign_in_to_import))

        onNodeWithText(getString(Res.string.janitor_sign_in_to_import)).performClick()
        waitForText("Finish sign-in")
        onNodeWithText("Finish sign-in").performClick()
        waitForText(getString(Res.string.janitor_import))

        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        waitUntil(timeoutMillis = WAIT_MILLIS) { characterCount(library) == 1 }
      }
    }
  }

  @Test
  fun import401OnFollowingReloadsTrending24h() = runComposeUiTest {
    LocalHttpStubServer { req ->
      when {
        req.path == "/hampter/characters/f1" && req.authorization != null ->
          StubHttpResponse.json("""{"message":"unauthorized"}""", status = 401)
        req.path == "/hampter/characters/f1" ->
          StubHttpResponse.json(detailJson("f1", "Followed Star", "Ally", "A followed star."))
        else -> signedInFeedResponse(req, followingEmpty = false)
      }
    }.use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl)) { library ->
        runBlocking { library.koin.get<JanitorSessionStore>().save(JanitorSession("tok", VALID_EXPIRES_AT)) }
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")

        onNodeWithText(getString(Res.string.janitor_list_following)).performScrollTo().performClick()
        waitForText("Followed Star")

        onNodeWithText("Followed Star").performClick()
        waitForText(getString(Res.string.janitor_import))
        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        val signInToImport = getString(Res.string.janitor_sign_in_to_import)
        waitForText(signInToImport)

        dismissByDrag(onNodeWithText(signInToImport), 760.dp)
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          onAllNodesWithText(signInToImport).fetchSemanticsNodes().isEmpty()
        }
        waitForText("Trending Lead")
        assertTrue(onAllNodesWithText(getString(Res.string.janitor_list_following)).fetchSemanticsNodes().isEmpty())
      }
    }
  }

  @Test
  fun resultCardFirstTagAlignsWithNameAndCreatorAtPhoneWidth() = runComposeUiTest {
    LocalHttpStubServer { req ->
      if (req.path == "/hampter/characters") {
        StubHttpResponse.json(pageJson(1, 34, 1, items = listOf(cardItem("c1", "Lyra", "Aria"))))
      } else {
        StubHttpResponse.json("""{"message":"not found"}""", status = 404)
      }
    }.use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { JanitorSessionLookup.SignedOut }) { library ->
        val navigator = showLibrary(library, width = 400.dp, height = 760.dp)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Lyra")
        onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        waitForIdle()

        val nameLeft = onNodeWithText("Lyra", useUnmergedTree = true).getBoundsInRoot().left
        val creatorLeft = onNodeWithText("by Aria", useUnmergedTree = true).getBoundsInRoot().left
        val firstTagLeft = onNodeWithText("Fantasy", useUnmergedTree = true).getBoundsInRoot().left - 8.dp
        assertEquals(nameLeft, creatorLeft)
        assertEquals(nameLeft, firstTagLeft)
      }
    }
  }

  @Test
  fun workbenchSlashShortcutFocusesSearchWhenSignedIn() = runComposeUiTest {
    LocalHttpStubServer { req -> signedInFeedResponse(req, followingEmpty = false) }.use { server ->
      LiveLibrary.use(extraModule = janitorModule(server.baseUrl) { SIGNED_IN }) { library ->
        val navigator = showLibrary(library, width = 1100.dp, height = 760.dp)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")

        val tab = onNodeWithText(getString(Res.string.janitor_list_trending_24h))
        tab.requestFocus()
        tab.performKeyInput { pressKey(Key.Slash) }
        waitForIdle()
        onNode(hasSetTextAction()).assertIsFocused()
      }
    }
  }

  private suspend fun ComposeUiTest.verifyDuplicateChoices(library: LiveLibrary) {
    onNodeWithText(getString(Res.string.janitor_import)).performClick()
    waitForText(getString(Res.string.already_title, "Sera"))
    onNodeWithText(getString(Res.string.cancel)).performClick()
    waitForIdle()
    assertEquals(1, characterCount(library))

    onNodeWithText(getString(Res.string.janitor_import)).performClick()
    waitForText(getString(Res.string.already_title, "Sera"))
    onNodeWithText(getString(Res.string.already_copy)).performClick()
    waitUntil(timeoutMillis = WAIT_MILLIS) { characterCount(library) == 2 }

    onNodeWithText(getString(Res.string.janitor_import)).performClick()
    waitForText(getString(Res.string.already_title, "Sera"))
    onNodeWithText(getString(Res.string.already_update, "Sera")).performClick()
    val updatedSnack = getString(Res.string.janitor_updated_snack, "Sera")
    waitForText(updatedSnack, timeoutMillis = ONE_SECOND_MILLIS)
    onNodeWithText(updatedSnack).assertIsDisplayed()
    assertEquals(2, characterCount(library))
  }

  private fun ComposeUiTest.showLibrary(
    library: LiveLibrary,
    width: Dp = 400.dp,
    height: Dp = 760.dp,
  ): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(width, height)) {
          GlorianaApp(
            koinEntryProvider(),
            escapeKey = EscapeKey(),
            navigator = navigator,
            messages = library.koin.get(),
          )
        }
      }
    }
    waitForIdle()
    return navigator
  }

  private fun ComposeUiTest.waitForText(
    text: String,
    substring: Boolean = false,
    timeoutMillis: Long = WAIT_MILLIS,
  ) {
    waitUntil(timeoutMillis = timeoutMillis) {
      onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
    }
  }
}

private fun characterCount(library: LiveLibrary): Int =
  runBlocking { library.koin.get<CharacterRepository>().characters().first().size }

private fun janitorModule(
  apiBaseUrl: String,
  webViewHost: JanitorSignInWebViewHost? = null,
  sessionLookup: (() -> JanitorSessionLookup)? = null,
): Module = module {
  single<DebugSwitches> {
    object : DebugSwitches {
      override fun isOn(switch: DebugSwitch): Boolean = false
      override fun take(signal: DebugSignal): Boolean = false
      override fun string(setting: DebugSetting): String? = when (setting) {
        JanitorDebugSetting.ApiBaseUrl, JanitorDebugSetting.AvatarBaseUrl -> apiBaseUrl
        else -> null
      }
    }
  }
  if (sessionLookup != null) {
    single<JanitorSessionProvider> { JanitorSessionProvider { sessionLookup() } }
  }
  if (webViewHost != null) {
    single<JanitorSignInWebViewHost> { webViewHost }
  }
}

private fun signedInFeedResponse(req: RecordedHttpRequest, followingEmpty: Boolean): StubHttpResponse {
  val query = req.query.orEmpty()
  return when {
    req.path != "/hampter/characters" -> StubHttpResponse.json("""{"message":"not found"}""", status = 404)
    query.contains("following=true") -> StubHttpResponse.json(
      if (followingEmpty) {
        pageJson(1, 34, 0, items = emptyList())
      } else {
        pageJson(1, 34, 1, items = listOf(cardItem("f1", "Followed Star", "Ally")))
      },
    )
    query.contains("search=dragon") ->
      StubHttpResponse.json(pageJson(1, 34, 1, items = listOf(cardItem("s1", "Ember Dragon", "Draco"))))
    query.contains("search=missing") -> StubHttpResponse.json(pageJson(1, 34, 0, items = emptyList()))
    query.contains("sort=popular") && query.contains("page=1") -> StubHttpResponse.json(
      pageJson(1, 6, 20_000, paginationLimit = 12, items = (1..6).map { cardItem("p1-$it", "Hero $it", "Maker") }),
    )
    query.contains("sort=popular") && query.contains("page=2") -> StubHttpResponse.json(
      pageJson(2, 6, 20_000, paginationLimit = 12, items = listOf(cardItem("p2-1", "Page Two Hero", "Maker"))),
    )
    else -> StubHttpResponse.json(pageJson(1, 34, 1, items = listOf(cardItem("t1", "Trending Lead", "Maker"))))
  }
}

private fun previewAndImportResponse(req: RecordedHttpRequest): StubHttpResponse = when (req.path) {
  "/hampter/characters" -> StubHttpResponse.json(
    pageJson(
      1,
      34,
      3,
      items = listOf(
        cardItem("pub-1", "Sera", "Kira"),
        cardItem("hid-open", "Veil", "Kira"),
        cardItem("hid-closed", "Vault", "Kira"),
      ),
    ),
  )
  "/hampter/characters/pub-1" -> StubHttpResponse.json(
    detailJson("pub-1", "Sera", "Kira", "A warm tavern keeper.", CreatorLimits(hasPrivateLorebook = true)),
  )
  "/hampter/characters/hid-open" -> StubHttpResponse.json(
    detailJson("hid-open", "Veil", "Kira", "Mysterious figure.", CreatorLimits(showsDefinition = false)),
  )
  "/hampter/characters/hid-closed" -> StubHttpResponse.json(
    detailJson(
      "hid-closed",
      "Vault",
      "Kira",
      "Locked away.",
      CreatorLimits(showsDefinition = false, allowsProxy = false),
    ),
  )
  else -> StubHttpResponse.json("""{"message":"not found"}""", status = 404)
}

private fun twoCardsImportResponse(req: RecordedHttpRequest): StubHttpResponse = when (req.path) {
  "/hampter/characters" -> StubHttpResponse.json(
    pageJson(
      1,
      34,
      2,
      items = listOf(
        cardItem("fc-1", "Followed Character One", "Ally"),
        cardItem("fc-2", "Followed Character Two", "Ally"),
      ),
    ),
  )
  "/hampter/characters/fc-1" -> StubHttpResponse.json(
    detailJson("fc-1", "Followed Character One", "Ally", "First card description."),
  )
  "/hampter/characters/fc-2" -> StubHttpResponse.json(
    detailJson("fc-2", "Followed Character Two", "Ally", "Second card description."),
  )
  else -> StubHttpResponse.json("""{"message":"not found"}""", status = 404)
}

private fun failureModeResponse(req: RecordedHttpRequest, mode: String): StubHttpResponse {
  val query = req.query.orEmpty()
  return when {
    mode == "500" -> StubHttpResponse.json("""{"message":"boom"}""", status = 500)
    mode == "html" -> StubHttpResponse.html(HTML_CHECK_PAGE, status = 403)
    mode == "401-following" && query.contains("following=true") ->
      StubHttpResponse.json("""{"message":"unauthorized"}""", status = 401)
    mode == "more-fail" && query.contains("page=1") -> StubHttpResponse.json(
      pageJson(1, 6, 20, items = (1..6).map { cardItem("m-$it", "Row $it", "Maker") }),
    )
    mode == "more-fail" && query.contains("page=2") -> StubHttpResponse.json("""{"message":"boom"}""", status = 500)
    mode == "import-fail" && req.path == "/hampter/characters/m-1" && req.authorization != null ->
      StubHttpResponse.json("""{"message":"boom"}""", status = 500)
    else -> StubHttpResponse.json(pageJson(1, 34, 1, items = listOf(cardItem("ok-1", "Recovered", "Maker"))))
  }
}

private fun pageJson(
  page: Int,
  size: Int,
  filteredTotal: Int,
  paginationLimit: Int = 10_000,
  items: List<String>,
): String = """{"data":[${items.joinToString(",")}],"page":$page,"size":$size,"total":$filteredTotal,""" +
  """"filtered_total":$filteredTotal,"pagination_limit":$paginationLimit,"total_relation":"eq"}"""

private fun cardItem(id: String, name: String, creator: String): String =
  """{"id":"$id","name":"$name","creator_id":"u1","creator_name":"$creator",""" +
    """"description":"Short blurb","tags":[{"name":"Fantasy"},{"name":"OC"}],"custom_tags":["Adventure"]}"""

private class CreatorLimits(
  val showsDefinition: Boolean = true,
  val allowsProxy: Boolean = true,
  val hasPrivateLorebook: Boolean = false,
)

private fun detailJson(
  id: String,
  name: String,
  creator: String,
  description: String,
  limits: CreatorLimits = CreatorLimits(),
): String {
  val scripts = if (limits.hasPrivateLorebook) {
    """[{"id":"lb-priv","type":"lorebook","is_public":false,"title":"Secret"}]"""
  } else {
    "[]"
  }
  return """{"id":"$id","name":"$name","creator_id":"u1","creator_name":"$creator",""" +
    """"description":"$description","showdefinition":${limits.showsDefinition},""" +
    """"allow_proxy":${limits.allowsProxy},"personality":"Warm and kind.",""" +
    """"scenario":"A quiet inn.","first_message":"Welcome in!",""" +
    """"example_dialogs":"","tags":[{"name":"Fantasy"}],"custom_tags":["Cozy"],"scripts":$scripts}"""
}
