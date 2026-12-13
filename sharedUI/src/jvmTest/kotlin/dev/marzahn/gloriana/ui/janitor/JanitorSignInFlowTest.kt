package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.debug.DebugSetting
import dev.marzahn.gloriana.logic.debug.DebugSignal
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.janitor.JanitorDebugSetting
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionCoordinator
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionStore
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorWebStorage
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.testing.LocalHttpStubServer
import dev.marzahn.gloriana.logic.testing.RecordedHttpRequest
import dev.marzahn.gloriana.logic.testing.StubHttpResponse
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInWebViewHost
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.janitor_import
import dev.marzahn.gloriana.ui.resources.janitor_list_following
import dev.marzahn.gloriana.ui.resources.janitor_more
import dev.marzahn.gloriana.ui.resources.janitor_sign_in
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_title
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_to_import
import dev.marzahn.gloriana.ui.resources.janitor_sign_out
import dev.marzahn.gloriana.ui.resources.janitor_signed_in
import dev.marzahn.gloriana.ui.resources.janitor_signed_in_snack
import dev.marzahn.gloriana.ui.resources.janitor_signed_out
import dev.marzahn.gloriana.ui.resources.janitor_signed_out_snack
import dev.marzahn.gloriana.ui.resources.janitor_title
import dev.marzahn.gloriana.ui.resources.unlock
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.NoKeychain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.Module
import org.koin.dsl.module
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val FLOW_WAIT_MILLIS = 5_000L
private const val FLOW_EXPIRES_AT = 4_102_444_800L
private const val STUB_TOKEN = "stub-janitor-jwt"
private const val COMPLETE_SIGN_IN_LABEL = "Complete stub sign-in"

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
class JanitorSignInFlowTest {
  @Test
  fun moreSignInOpensSignInScreenAndReturnsSignedInWithFollowing() = runComposeUiTest {
    val webStorage = CountingWebStorage()
    val webViewHost = StubSignInWebViewHost()
    LocalHttpStubServer(::signInFlowResponse).use { server ->
      LiveLibrary.use(extraModule = flowModule(server.baseUrl, webViewHost, webStorage)) { library ->
        val announced = CopyOnWriteArrayList<AppMessage>()
        val listener = CoroutineScope(Dispatchers.Default).launch {
          library.koin.get<AppMessages>().messages.collect { announced.add(it) }
        }
        try {
          val navigator = showLibrary(library)
          runOnIdle { navigator.openJanitorBrowse() }
          waitForText("Trending Lead")
          onNodeWithText(getString(Res.string.janitor_signed_out)).assertIsDisplayed()
          assertTrue(onAllNodesWithText(getString(Res.string.janitor_list_following)).fetchSemanticsNodes().isEmpty())

          clickMoreMenuItem(getString(Res.string.janitor_sign_in))

          waitForText(getString(Res.string.janitor_sign_in_title))
          assertEquals("${server.baseUrl}/login", webViewHost.lastLoginUrl)
          assertEquals(JanitorSignInRoute, navigator.stack(Destination.Library).last())

          onNodeWithText(COMPLETE_SIGN_IN_LABEL).performClick()

          waitForText(getString(Res.string.janitor_signed_in))
          assertEquals(JanitorBrowseRoute, navigator.stack(Destination.Library).last())
          val signedInSnack = getString(Res.string.janitor_signed_in_snack)
          waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) { announced.count { it.text == signedInSnack } == 1 }
          assertEquals(1, announced.count { it.text == signedInSnack })
          assertTrue(runBlocking { library.koin.get<JanitorSessionStore>().hasStoredSession() })
          assertEquals(1, webStorage.clearedCount.get())

          onNodeWithText(getString(Res.string.janitor_list_following)).performScrollTo().performClick()
          waitForText("Followed Star")
          assertTrue(
            server.recorded.any {
              it.query?.contains("following=true") == true && it.authorization == "Bearer $STUB_TOKEN"
            },
          )
        } finally {
          listener.cancel()
        }
      }
    }
  }

  @Test
  fun previewSignInToImportOpensSignInAndReturnsToPreviewWithImport() = runComposeUiTest {
    val webStorage = CountingWebStorage()
    val webViewHost = StubSignInWebViewHost()
    LocalHttpStubServer(::signInFlowResponse).use { server ->
      LiveLibrary.use(extraModule = flowModule(server.baseUrl, webViewHost, webStorage)) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")

        onNodeWithText("Trending Lead").performClick()
        waitForText(getString(Res.string.janitor_sign_in_to_import))
        onNodeWithText(getString(Res.string.janitor_sign_in_to_import)).performClick()

        waitForText(getString(Res.string.janitor_sign_in_title))
        onNodeWithText(COMPLETE_SIGN_IN_LABEL).performClick()

        waitForText(getString(Res.string.janitor_import))
        onNodeWithText(getString(Res.string.janitor_import)).performClick()
        waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) { characterCount(library) == 1 }
      }
    }
  }

  @Test
  fun moreSignOutClearsSessionHidesFollowingAndReturnsToTrending24h() = runComposeUiTest {
    val webStorage = CountingWebStorage()
    val webViewHost = StubSignInWebViewHost()
    LocalHttpStubServer(::signInFlowResponse).use { server ->
      LiveLibrary.use(extraModule = flowModule(server.baseUrl, webViewHost, webStorage)) { library ->
        val announced = CopyOnWriteArrayList<AppMessage>()
        val listener = CoroutineScope(Dispatchers.Default).launch {
          library.koin.get<AppMessages>().messages.collect { announced.add(it) }
        }
        try {
          val navigator = showLibrary(library)
          runOnIdle { navigator.openJanitorBrowse() }
          waitForText("Trending Lead")

          clickMoreMenuItem(getString(Res.string.janitor_sign_in))
          waitForText(COMPLETE_SIGN_IN_LABEL)
          onNodeWithText(COMPLETE_SIGN_IN_LABEL).performClick()
          waitForText(getString(Res.string.janitor_signed_in))

          val keysDir = library.koin.get<LibraryDirectory>().path().resolve("keys")
          assertTrue(Files.exists(keysDir.resolve("janitor-key.json")))
          assertTrue(Files.exists(keysDir.resolve("janitor-session.json")))

          onNodeWithText(getString(Res.string.janitor_list_following)).performScrollTo().performClick()
          waitForText("Followed Star")

          val requestCountBeforeSignOut = server.recorded.size
          clickMoreMenuItem(getString(Res.string.janitor_sign_out))

          waitForText(getString(Res.string.janitor_signed_out))
          waitForText("Trending Lead")
          assertTrue(onAllNodesWithText(getString(Res.string.janitor_list_following)).fetchSemanticsNodes().isEmpty())
          assertFalse(runBlocking { library.koin.get<JanitorSessionStore>().hasStoredSession() })
          assertFalse(Files.exists(keysDir.resolve("janitor-key.json")))
          assertFalse(Files.exists(keysDir.resolve("janitor-session.json")))
          assertEquals(2, webStorage.clearedCount.get())
          val signedOutSnack = getString(Res.string.janitor_signed_out_snack)
          waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) { announced.any { it.text == signedOutSnack } }
          assertTrue(
            server.recorded.drop(requestCountBeforeSignOut).any {
              it.path == "/hampter/characters" &&
                it.query?.contains("sort=trending24") == true &&
                it.authorization == null
            },
          )
        } finally {
          listener.cancel()
        }
      }
    }
  }

  @Test
  fun cancellingSignInByBackOrSystemBackReturnsSignedOutAndAllowsRetry() = runComposeUiTest {
    val webStorage = CountingWebStorage()
    val webViewHost = StubSignInWebViewHost()
    LocalHttpStubServer(::signInFlowResponse).use { server ->
      LiveLibrary.use(extraModule = flowModule(server.baseUrl, webViewHost, webStorage)) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")

        clickMoreMenuItem(getString(Res.string.janitor_sign_in))
        waitForText(getString(Res.string.janitor_sign_in_title))

        onNodeWithText(getString(Res.string.janitor_title)).performClick()
        waitForText(getString(Res.string.janitor_signed_out))
        assertEquals(JanitorBrowseRoute, navigator.stack(Destination.Library).last())
        assertFalse(runBlocking { library.koin.get<JanitorSessionStore>().hasStoredSession() })
        waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) { webStorage.clearedCount.get() == 1 }

        clickMoreMenuItem(getString(Res.string.janitor_sign_in))
        waitForText(getString(Res.string.janitor_sign_in_title))

        runOnIdle { navigator.pop(Destination.Library) }
        waitForText(getString(Res.string.janitor_signed_out))
        assertFalse(runBlocking { library.koin.get<JanitorSessionStore>().hasStoredSession() })
        waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) { webStorage.clearedCount.get() == 2 }

        clickMoreMenuItem(getString(Res.string.janitor_sign_in))
        waitForText(getString(Res.string.janitor_sign_in_title))
      }
    }
  }

  @Test
  fun expandedSignInOpensDialogAndSupportsSignInSignOutSignInAgain() = runComposeUiTest {
    val webStorage = CountingWebStorage()
    val webViewHost = StubSignInWebViewHost()
    LocalHttpStubServer(::signInFlowResponse).use { server ->
      LiveLibrary.use(extraModule = flowModule(server.baseUrl, webViewHost, webStorage)) { library ->
        val navigator = showLibrary(library, width = 1100.dp, height = 760.dp)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")

        clickMoreMenuItem(getString(Res.string.janitor_sign_in))
        waitForText(getString(Res.string.janitor_sign_in_title))
        assertEquals(JanitorSignInRoute, navigator.stack(Destination.Library).last())

        val signInTitle = getString(Res.string.janitor_sign_in_title)
        onNodeWithContentDescription(getString(Res.string.close)).performClick()
        waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) {
          onAllNodesWithText(signInTitle).fetchSemanticsNodes().isEmpty()
        }
        onNodeWithText(getString(Res.string.janitor_signed_out)).assertIsDisplayed()

        clickMoreMenuItem(getString(Res.string.janitor_sign_in))
        waitForText(COMPLETE_SIGN_IN_LABEL)
        onNodeWithText(COMPLETE_SIGN_IN_LABEL).performClick()
        waitForText(getString(Res.string.janitor_signed_in))

        clickMoreMenuItem(getString(Res.string.janitor_sign_out))
        waitForText(getString(Res.string.janitor_signed_out))

        clickMoreMenuItem(getString(Res.string.janitor_sign_in))
        waitForText(getString(Res.string.janitor_sign_in_title))
        onNodeWithText(COMPLETE_SIGN_IN_LABEL).assertIsDisplayed()
      }
    }
  }

  @Test
  fun poppingSignInThroughOpenJanitorBrowseClearsWebStorageAndDoesNotReopenSignIn() = runComposeUiTest {
    val webStorage = CountingWebStorage()
    val webViewHost = StubSignInWebViewHost()
    LocalHttpStubServer(::signInFlowResponse).use { server ->
      LiveLibrary.use(extraModule = flowModule(server.baseUrl, webViewHost, webStorage)) { library ->
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")

        clickMoreMenuItem(getString(Res.string.janitor_sign_in))
        waitForText(getString(Res.string.janitor_sign_in_title))

        runOnIdle { navigator.returnToRoot(Destination.Library) }
        waitForIdle()
        waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) { webStorage.clearedCount.get() == 1 }

        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")
        assertEquals(JanitorBrowseRoute, navigator.stack(Destination.Library).last())

        clickMoreMenuItem(getString(Res.string.janitor_sign_in))
        waitForText(getString(Res.string.janitor_sign_in_title))
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")
        assertEquals(JanitorBrowseRoute, navigator.stack(Destination.Library).last())
        waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) { webStorage.clearedCount.get() == 2 }

        onNodeWithText("Trending Lead").performClick()
        waitForText(getString(Res.string.janitor_sign_in_to_import))
      }
    }
  }

  @Test
  fun sessionExpiryDuringActiveSignInClearsStoredSessionWithoutClearingWebStorage() = runComposeUiTest {
    val webStorage = CountingWebStorage()
    val webViewHost = StubSignInWebViewHost()
    LocalHttpStubServer(::signInFlowResponse).use { server ->
      LiveLibrary.use(extraModule = flowModule(server.baseUrl, webViewHost, webStorage)) { library ->
        val store = library.koin.get<JanitorSessionStore>()
        val coordinator = library.koin.get<JanitorSessionCoordinator>()
        runBlocking { store.save(JanitorSession(STUB_TOKEN, FLOW_EXPIRES_AT)) }
        assertTrue(runBlocking { store.hasStoredSession() })

        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")

        runOnIdle { navigator.openJanitorSignIn() }
        waitForText(getString(Res.string.janitor_sign_in_title))

        runBlocking { coordinator.signOut() }
        assertFalse(runBlocking { store.hasStoredSession() })
        assertEquals(0, webStorage.clearedCount.get())

        onNodeWithText(getString(Res.string.janitor_title)).performClick()
        waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) { webStorage.clearedCount.get() == 1 }
      }
    }
  }

  @Test
  fun resizingExpandedToCompactMidSignInKeepsPendingPassphraseSession() = runComposeUiTest {
    val webStorage = CountingWebStorage()
    val webViewHost = StubSignInWebViewHost()
    LocalHttpStubServer(::signInFlowResponse).use { server ->
      LiveLibrary.use(
        keychain = NoKeychain,
        extraModule = flowModule(server.baseUrl, webViewHost, webStorage),
      ) { library ->
        runBlocking {
          val vault = library.koin.get<KeyVault>()
          vault.prepare()
          vault.setPassphrase("correct horse".toCharArray())
        }
        library.restart()

        val widthState = mutableStateOf(1100.dp)
        val navigator = showLibrary(library, widthState = widthState)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForText("Trending Lead")

        val unlockLabel = getString(Res.string.unlock)
        clickMoreMenuItem(getString(Res.string.janitor_sign_in))
        waitForText(unlockLabel)
        onNodeWithText(getString(Res.string.janitor_sign_in_title)).assertIsDisplayed()

        onNodeWithText(getString(Res.string.cancel)).performClick()
        waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) {
          onAllNodesWithText(unlockLabel).fetchSemanticsNodes().isEmpty()
        }
        onNodeWithText(COMPLETE_SIGN_IN_LABEL).performClick()
        waitForText(unlockLabel)

        runOnIdle { widthState.value = 400.dp }
        waitForIdle()
        onNodeWithText(unlockLabel).assertIsDisplayed()
        onNode(hasSetTextAction()).performTextInput("correct horse")
        onNodeWithText(unlockLabel).performClick()

        waitForText(getString(Res.string.janitor_signed_in))
        assertEquals(JanitorBrowseRoute, navigator.stack(Destination.Library).last())
      }
    }
  }

  @Test
  fun signInFinishingWithoutBrowseEntryStillOpensBrowseSignedInWithFollowing() = runComposeUiTest {
    val webStorage = CountingWebStorage()
    val webViewHost = StubSignInWebViewHost()
    LocalHttpStubServer(::signInFlowResponse).use { server ->
      LiveLibrary.use(extraModule = flowModule(server.baseUrl, webViewHost, webStorage)) { library ->
        val coordinator = library.koin.get<JanitorSessionCoordinator>()
        val navigator = showLibrary(library)
        runOnIdle { navigator.openJanitorSignIn() }
        waitForText(COMPLETE_SIGN_IN_LABEL)

        onNodeWithText(COMPLETE_SIGN_IN_LABEL).performClick()
        waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) { coordinator.signInVersion.value == 1 }
        assertTrue(runBlocking { coordinator.isSignedIn() })

        runOnIdle { navigator.openJanitorBrowse() }
        waitForText(getString(Res.string.janitor_signed_in))
        onNodeWithText(getString(Res.string.janitor_list_following)).performScrollTo().performClick()
        waitForText("Followed Star")
      }
    }
  }

  private fun ComposeUiTest.showLibrary(
    library: LiveLibrary,
    width: Dp = 400.dp,
    height: Dp = 760.dp,
    widthState: MutableState<Dp> = mutableStateOf(width),
  ): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(widthState.value, height)) {
          GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator)
        }
      }
    }
    waitForIdle()
    return navigator
  }

  private suspend fun ComposeUiTest.clickMoreMenuItem(label: String) {
    onNodeWithContentDescription(getString(Res.string.janitor_more)).performClick()
    val matcher = hasText(label) and hasAnyAncestor(isPopup())
    waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) {
      onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }
    onNode(matcher).performClick()
  }

  private fun ComposeUiTest.waitForText(text: String) {
    waitUntil(timeoutMillis = FLOW_WAIT_MILLIS) {
      onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
  }
}

private class CountingWebStorage : JanitorWebStorage {
  val clearedCount = AtomicInteger(0)

  override suspend fun clear() {
    clearedCount.incrementAndGet()
  }
}

private class StubSignInWebViewHost : JanitorSignInWebViewHost {
  override val isSupported: Boolean = true
  var lastLoginUrl: String? = null

  @Composable
  override fun Content(
    loginUrl: String,
    apiBaseUrl: String,
    attempt: Int,
    onResult: (JanitorSignInResult) -> Unit,
    modifier: Modifier,
  ) {
    lastLoginUrl = loginUrl
    Button(
      onClick = { onResult(JanitorSignInResult.SignedIn(JanitorSession(STUB_TOKEN, FLOW_EXPIRES_AT))) },
      modifier = modifier,
    ) {
      Text(COMPLETE_SIGN_IN_LABEL)
    }
  }
}

private fun flowModule(
  apiBaseUrl: String,
  webViewHost: JanitorSignInWebViewHost,
  webStorage: JanitorWebStorage,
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
  single<JanitorSignInWebViewHost> { webViewHost }
  single<JanitorWebStorage> { webStorage }
}

private fun characterCount(library: LiveLibrary): Int =
  runBlocking { library.koin.get<CharacterRepository>().characters().first().size }

private fun signInFlowResponse(req: RecordedHttpRequest): StubHttpResponse {
  val query = req.query.orEmpty()
  return when {
    req.path == "/hampter/characters" && query.contains("following=true") -> {
      if (req.authorization == "Bearer $STUB_TOKEN") {
        StubHttpResponse.json(
          """{"data":[{"id":"f1","name":"Followed Star","creator_id":"u2","creator_name":"Ally",""" +
            """"description":"Followed creator card","tags":[{"name":"Fantasy"}],"custom_tags":[]}],"page":1,""" +
            """"size":34,"total":1,"filtered_total":1,"pagination_limit":10000,"total_relation":"eq"}""",
        )
      } else {
        StubHttpResponse.json("""{"message":"unauthorized"}""", status = 401)
      }
    }
    req.path == "/hampter/characters" -> StubHttpResponse.json(
      """{"data":[{"id":"t1","name":"Trending Lead","creator_id":"u1","creator_name":"Maker",""" +
        """"description":"A trending card","tags":[{"name":"Fantasy"}],"custom_tags":[]}],"page":1,""" +
        """"size":34,"total":1,"filtered_total":1,"pagination_limit":10000,"total_relation":"eq"}""",
    )
    req.path == "/hampter/characters/t1" -> StubHttpResponse.json(
      """{"id":"t1","name":"Trending Lead","creator_id":"u1","creator_name":"Maker",""" +
        """"description":"A trending card","showdefinition":true,"allow_proxy":true,""" +
        """"personality":"Warm and steady.","scenario":"At the harbor.","first_message":"Hello!",""" +
        """"example_dialogs":"","tags":[{"name":"Fantasy"}],"custom_tags":[],"scripts":[]}""",
    )
    else -> StubHttpResponse.json("""{"message":"not found"}""", status = 404)
  }
}
