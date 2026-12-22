package dev.marzahn.gloriana.desktop.janitor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorHostPolicy
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInRetryPolicy
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefConfig
import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val API_BASE_URL = "https://janitorai.com"
private const val LOGIN_URL = "https://janitorai.com/login"
private const val SYNTHETIC_TOKEN = "desktop-synthetic-jwt-4f9e2c1a"
private const val SYNTHETIC_EXPIRES_AT = 1_960_000_000L

class DesktopJanitorSignInSessionTest {
  @Test
  fun ignoresLoginAndThirdPartyOriginsWithoutReadingCookiesOrRunningScript() {
    var cookieReads = 0
    var scriptReads = 0
    val results = mutableListOf<JanitorSignInResult>()
    val session = DesktopJanitorSignInSession(
      apiBaseUrl = API_BASE_URL,
      readCookies = {
        cookieReads++
        emptyMap()
      },
      evaluateScript = {
        scriptReads++
        null
      },
      scheduleRetry = { _, _ -> },
      onTerminal = results::add,
    )

    session.onMainFrameLoadEnd(LOGIN_URL)
    session.onMainFrameLoadEnd("$API_BASE_URL/auth/callback?code=123")
    session.onMainFrameLoadEnd("https://accounts.google.com/o/oauth2/auth")
    session.onMainFrameLoadEnd("https://discord.com/oauth2/authorize")

    assertEquals(0, cookieReads)
    assertEquals(0, scriptReads)
    assertEquals(emptyList(), results)
  }

  @Test
  fun settledNavigationReadsChunkedSupabaseCookiesWithoutScriptFallback() {
    val payload = """{"access_token":"$SYNTHETIC_TOKEN","expires_at":$SYNTHETIC_EXPIRES_AT}"""
    val encoded = "base64-${Base64.getEncoder().encodeToString(payload.encodeToByteArray())}"
    val split = encoded.length / 2
    var scriptReads = 0
    val results = mutableListOf<JanitorSignInResult>()
    val session = DesktopJanitorSignInSession(
      apiBaseUrl = API_BASE_URL,
      readCookies = {
        mapOf(
          "sb-demo-auth-token.0" to encoded.substring(0, split),
          "sb-demo-auth-token.1" to encoded.substring(split),
        )
      },
      evaluateScript = {
        scriptReads++
        null
      },
      scheduleRetry = { _, _ -> },
      onTerminal = results::add,
    )

    session.onMainFrameLoadEnd("$API_BASE_URL/")
    session.onWindowClosed()

    assertEquals(0, scriptReads)
    assertEquals(
      listOf<JanitorSignInResult>(JanitorSignInResult.SignedIn(JanitorSession(SYNTHETIC_TOKEN, SYNTHETIC_EXPIRES_AT))),
      results,
    )
  }

  @Test
  fun settledNavigationFallsBackToReadOnlyScriptAndMapsMissingSessionToUnreadable() {
    val okResults = mutableListOf<JanitorSignInResult>()
    val okSession = DesktopJanitorSignInSession(
      apiBaseUrl = API_BASE_URL,
      readCookies = { emptyMap() },
      evaluateScript = { """{"access_token":"$SYNTHETIC_TOKEN","expires_at":$SYNTHETIC_EXPIRES_AT}""" },
      scheduleRetry = { _, _ -> },
      onTerminal = okResults::add,
    )
    okSession.onMainFrameLoadEnd("$API_BASE_URL/explore")
    assertEquals(
      listOf<JanitorSignInResult>(JanitorSignInResult.SignedIn(JanitorSession(SYNTHETIC_TOKEN, SYNTHETIC_EXPIRES_AT))),
      okResults,
    )

    val unreadableResults = mutableListOf<JanitorSignInResult>()
    val unreadableSession = DesktopJanitorSignInSession(
      apiBaseUrl = API_BASE_URL,
      readCookies = { emptyMap() },
      evaluateScript = { null },
      scheduleRetry = { _, action -> action() },
      onTerminal = unreadableResults::add,
      retryPolicy = JanitorSignInRetryPolicy(maxAttempts = 2, retryDelayMs = 0L),
    )
    unreadableSession.onMainFrameLoadEnd("$API_BASE_URL/explore")
    assertEquals(
      listOf<JanitorSignInResult>(JanitorSignInResult.Failed(JanitorFailure.Unreadable)),
      unreadableResults,
    )
  }

  @Test
  fun navigatedBeforeSessionWrittenDoesNotFailUntilLoadEnd() {
    var scriptPayload: String? = null
    val results = mutableListOf<JanitorSignInResult>()
    val session = DesktopJanitorSignInSession(
      apiBaseUrl = API_BASE_URL,
      readCookies = { emptyMap() },
      evaluateScript = { scriptPayload },
      scheduleRetry = { _, _ -> },
      onTerminal = results::add,
    )

    session.onMainFrameNavigated("$API_BASE_URL/explore")
    assertEquals(emptyList(), results)

    scriptPayload = """{"access_token":"$SYNTHETIC_TOKEN","expires_at":$SYNTHETIC_EXPIRES_AT}"""
    session.onMainFrameLoadEnd("$API_BASE_URL/explore")
    assertEquals(
      listOf<JanitorSignInResult>(JanitorSignInResult.SignedIn(JanitorSession(SYNTHETIC_TOKEN, SYNTHETIC_EXPIRES_AT))),
      results,
    )
  }

  @Test
  fun loadEndJoinsRunningProbeWhenSessionIsWrittenAsynchronouslyAfterLoadEnd() {
    var scriptPayload: String? = null
    val pendingRetries = ArrayDeque<() -> Unit>()
    val results = mutableListOf<JanitorSignInResult>()
    val session = DesktopJanitorSignInSession(
      apiBaseUrl = API_BASE_URL,
      readCookies = { emptyMap() },
      evaluateScript = { scriptPayload },
      scheduleRetry = { _, action -> pendingRetries.addLast(action) },
      onTerminal = results::add,
      retryPolicy = JanitorSignInRetryPolicy(maxAttempts = 3, retryDelayMs = 50L),
    )

    session.onMainFrameNavigated("$API_BASE_URL/explore")
    assertEquals(emptyList(), results)
    assertEquals(1, pendingRetries.size)

    session.onMainFrameLoadEnd("$API_BASE_URL/explore")
    assertEquals(emptyList(), results)
    assertEquals(1, pendingRetries.size)

    scriptPayload = """{"access_token":"$SYNTHETIC_TOKEN","expires_at":$SYNTHETIC_EXPIRES_AT}"""
    pendingRetries.removeFirst().invoke()
    assertEquals(
      listOf<JanitorSignInResult>(JanitorSignInResult.SignedIn(JanitorSession(SYNTHETIC_TOKEN, SYNTHETIC_EXPIRES_AT))),
      results,
    )
  }

  @Test
  fun spaNavigationWithoutLoadEndFailsWithUnreadableOnceRetriesExhaust() {
    val pendingRetries = ArrayDeque<() -> Unit>()
    val results = mutableListOf<JanitorSignInResult>()
    val session = DesktopJanitorSignInSession(
      apiBaseUrl = API_BASE_URL,
      readCookies = { emptyMap() },
      evaluateScript = { null },
      scheduleRetry = { _, action -> pendingRetries.addLast(action) },
      onTerminal = results::add,
      retryPolicy = JanitorSignInRetryPolicy(maxAttempts = 2, retryDelayMs = 50L),
    )

    session.onMainFrameNavigated("$API_BASE_URL/")
    assertEquals(emptyList(), results)
    assertEquals(1, pendingRetries.size)

    pendingRetries.removeFirst().invoke()
    assertEquals(listOf<JanitorSignInResult>(JanitorSignInResult.Failed(JanitorFailure.Unreadable)), results)
  }

  @Test
  fun loadErrorsAndWindowCloseEmitOnceAndIgnoreAbortedRedirects() {
    val errorResults = mutableListOf<JanitorSignInResult>()
    val errorSession = DesktopJanitorSignInSession(
      apiBaseUrl = API_BASE_URL,
      readCookies = { emptyMap() },
      evaluateScript = { null },
      scheduleRetry = { _, _ -> },
      onTerminal = errorResults::add,
    )
    errorSession.onMainFrameLoadError(isAborted = true)
    assertEquals(emptyList(), errorResults)
    errorSession.onMainFrameLoadError(isAborted = false)
    errorSession.onWindowClosed()
    assertEquals(listOf<JanitorSignInResult>(JanitorSignInResult.Failed(JanitorFailure.Offline)), errorResults)

    val cancelResults = mutableListOf<JanitorSignInResult>()
    val cancelSession = DesktopJanitorSignInSession(
      apiBaseUrl = API_BASE_URL,
      readCookies = { emptyMap() },
      evaluateScript = { null },
      scheduleRetry = { _, _ -> },
      onTerminal = cancelResults::add,
    )
    cancelSession.onWindowClosed()
    cancelSession.onMainFrameLoadError(isAborted = false)
    assertEquals(listOf<JanitorSignInResult>(JanitorSignInResult.Cancelled), cancelResults)
  }

  @Test
  fun protocolRoundTripsAllOutcomesAndIgnoresLeadingChromiumNoise() {
    val cases = listOf(
      JanitorSignInResult.SignedIn(JanitorSession(SYNTHETIC_TOKEN, SYNTHETIC_EXPIRES_AT)),
      JanitorSignInResult.Cancelled,
      JanitorSignInResult.Failed(JanitorFailure.Offline),
      JanitorSignInResult.Failed(JanitorFailure.Unreadable),
      JanitorSignInResult.Failed(JanitorFailure.DisallowedHost),
    )

    cases.forEach { expected ->
      val noisyStdout = "DevTools listening on ws://127.0.0.1:0\n${DesktopJanitorSignInProtocol.encode(expected)}\n"
      assertEquals(expected, DesktopJanitorSignInProtocol.decode(noisyStdout))
    }
    assertNull(DesktopJanitorSignInProtocol.decode("unrelated output without prefix"))
  }

  @Test
  fun devToolsExtractorReturnsStringValuesAndRejectsErrors() {
    val ok = """{"result":{"type":"string","value":"{\"access_token\":\"$SYNTHETIC_TOKEN\"}"}}"""
    assertEquals("""{"access_token":"$SYNTHETIC_TOKEN"}""", extractDevToolsStringResult(ok))
    assertNull(
      extractDevToolsStringResult("""{"result":{"type":"object","subtype":"null"}}"""),
    )
    assertNull(extractDevToolsStringResult("""{"exceptionDetails":{"text":"boom"}}"""))
    assertNull(extractDevToolsStringResult("not json"))
  }

  @Test
  fun hostIsolationRefusesUnrelatedLoginUrlsAndKeepsChatRendererDeadProxyUnchanged() = runTest {
    assertTrue(JanitorHostPolicy.isAllowedLoginUrl(LOGIN_URL, API_BASE_URL))
    assertTrue(JanitorHostPolicy.isAllowedLoginUrl("http://127.0.0.1:9999/login", "http://127.0.0.1:9999"))
    assertFalse(JanitorHostPolicy.isAllowedLoginUrl("https://evil.example/login", "https://evil.example"))
    assertFalse(
      JanitorHostPolicy.isAllowedLoginUrl("https://janitorai.com.evil.example/login", API_BASE_URL),
    )
    assertFalse(JanitorHostPolicy.isAllowedLoginUrl("https://janitorai.com/characters", API_BASE_URL))
    assertFalse(JanitorHostPolicy.isAllowedLoginUrl("https://evil.example/login", API_BASE_URL))

    var commandBuilt = false
    val runner = DesktopJanitorSignInProcessRunner(
      processes = DesktopJanitorSignInProcesses(),
      problemLog = NoProblemExpected,
      commandBuilder = { _, _ ->
        commandBuilt = true
        emptyList()
      },
    )
    assertEquals(
      JanitorSignInResult.Failed(JanitorFailure.DisallowedHost),
      runner.run("https://evil.example/login", API_BASE_URL),
    )
    assertFalse(commandBuilt)

    assertFalse(DesktopJcefProfile.SignInHelper.chromiumArgs.any { it.startsWith("--proxy-server=") })
    assertTrue(DesktopJcefProfile.SignInHelper.chromiumArgs.contains("--disable-background-networking"))
    assertTrue(DesktopJcefProfile.SignInHelper.chromiumArgs.contains("--disable-component-update"))

    assertTrue(DesktopJcefConfig.ChromiumArgs.contains("--proxy-server=http://${DesktopJcefConfig.DEAD_LOCAL_PROXY}"))
    assertTrue(DesktopJcefConfig.ChromiumArgs.contains("--proxy-bypass-list=<-loopback>"))
    assertTrue(DesktopJcefConfig.ChromiumArgs.contains("--force-webrtc-ip-handling-policy=disable_non_proxied_udp"))
  }

  @Test
  fun extractJcefJvmArgsRequiresAddModulesAndBuildsHelperCommand() {
    val extractedFlags = DesktopJanitorSignInLaunch.extractJcefJvmArgs(
      listOf(
        "-Xmx512m",
        "--add-modules=jcef",
        "--enable-native-access=jcef",
        "--enable-native-access",
        "ALL-UNNAMED",
        "-Dunrelated=true",
      ),
    )
    assertEquals(
      listOf("--add-modules=jcef", "--enable-native-access=jcef", "--enable-native-access", "ALL-UNNAMED"),
      extractedFlags,
    )
    assertEquals(
      listOf("--add-modules", "jcef"),
      DesktopJanitorSignInLaunch.extractJcefJvmArgs(listOf("--add-modules", "jcef")),
    )
    assertFailsWith<IllegalStateException> {
      DesktopJanitorSignInLaunch.extractJcefJvmArgs(emptyList())
    }
    assertFailsWith<IllegalStateException> {
      DesktopJanitorSignInLaunch.extractJcefJvmArgs(listOf("-Xmx512m", "--enable-native-access=jcef"))
    }

    val helperCmd = DesktopJanitorSignInLaunch.buildHelperCommand(
      loginUrl = LOGIN_URL,
      apiBaseUrl = API_BASE_URL,
      javaHome = "/opt/jbr",
      classPath = "/app/gloriana.jar",
      osName = "Mac OS X",
    )
    assertTrue(helperCmd.contains("--add-modules=jcef"))
    assertFalse(helperCmd.any { it.contains("useSystemProxies") })
    assertTrue(helperCmd.contains(DesktopJanitorSignInLaunch.HELPER_MAIN_CLASS))
  }

  @Test
  fun processRunnerSpawnsHelperAndDecodesSignedInResult() = runBlocking {
    val processes = DesktopJanitorSignInProcesses()
    val runner = DesktopJanitorSignInProcessRunner(
      processes = processes,
      problemLog = NoProblemExpected,
      commandBuilder = { _, _ -> fakeHelperCommand("success") },
    )

    val result = withTimeout(10.seconds) {
      runner.run(LOGIN_URL, API_BASE_URL)
    }

    assertEquals(
      JanitorSignInResult.SignedIn(JanitorSession(SYNTHETIC_TOKEN, SYNTHETIC_EXPIRES_AT)),
      result,
    )
    assertEquals(0, processes.activeCount())
  }

  @Test
  fun aFailureInTheHelperReachesTheProblemLogWithoutItsMessage() = runBlocking {
    val problems = mutableListOf<String>()
    val runner = DesktopJanitorSignInProcessRunner(
      processes = DesktopJanitorSignInProcesses(),
      problemLog = ProblemLog { message, cause -> problems += "$message\n${cause.stackTraceToString()}" },
      commandBuilder = { _, _ -> fakeHelperCommand("failure") },
    )

    val result = withTimeout(10.seconds) {
      runner.run(LOGIN_URL, API_BASE_URL)
    }

    assertEquals(JanitorSignInResult.Failed(JanitorFailure.Offline), result)
    assertContains(problems.single(), "java.lang.UnsatisfiedLinkError")
    assertContains(problems.single(), "at ${FakeDesktopJanitorSignInHelper::class.java.name}.main(")
    assertFalse(SYNTHETIC_TOKEN in problems.single())
  }

  @Test
  fun aHelperThatCantBeStartedFailsAsOfflineAndLeavesItsCause() = runBlocking {
    val runner = DesktopJanitorSignInProcessRunner(
      processes = DesktopJanitorSignInProcesses(),
      problemLog = NoProblemExpected,
      commandBuilder = { _, _ -> listOf("/no/such/java") },
    )

    RecordedFallbacks().use { fallbacks ->
      assertEquals(JanitorSignInResult.Failed(JanitorFailure.Offline), runner.run(LOGIN_URL, API_BASE_URL))
      assertContains(fallbacks.entries.single(), "java.io.IOException")
    }
  }

  @Test
  fun aFailingScriptReadIsRecordedOnceForAllRetriesOfASignIn() {
    val results = mutableListOf<JanitorSignInResult>()
    val session = DesktopJanitorSignInSession(
      apiBaseUrl = API_BASE_URL,
      readCookies = { emptyMap() },
      evaluateScript = { throw IllegalStateException("devtools closed") },
      scheduleRetry = { _, action -> action() },
      onTerminal = results::add,
      retryPolicy = JanitorSignInRetryPolicy(maxAttempts = 3, retryDelayMs = 0L),
    )

    RecordedFallbacks().use { fallbacks ->
      session.onMainFrameLoadEnd("$API_BASE_URL/explore")

      assertEquals(listOf<JanitorSignInResult>(JanitorSignInResult.Failed(JanitorFailure.Unreadable)), results)
      assertContains(fallbacks.entries.single(), "java.lang.IllegalStateException")
    }
  }

  @Test
  fun processRunnerDestroysAndUntracksChildProcessOnCoroutineCancel() = runBlocking {
    val processes = DesktopJanitorSignInProcesses()
    ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
      server.soTimeout = 10_000
      val runner = DesktopJanitorSignInProcessRunner(
        processes = processes,
        problemLog = NoProblemExpected,
        commandBuilder = { _, _ -> fakeHelperCommand("hang", server.localPort.toString()) },
      )

      val job = launch(Dispatchers.Default) {
        runner.run(LOGIN_URL, API_BASE_URL)
      }
      val pid = server.accept().use { socket ->
        socket.getInputStream().bufferedReader().readLine().trim().toLong()
      }
      try {
        assertTrue(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false))
        assertEquals(1, processes.activeCount())

        val cancelStarted = TimeSource.Monotonic.markNow()
        withTimeout(5.seconds) {
          job.cancelAndJoin()
        }
        val cancelElapsed = cancelStarted.elapsedNow()

        assertTrue(cancelElapsed < 1.seconds, "cancel took $cancelElapsed, expected prompt termination")
        assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false))
        assertEquals(0, processes.activeCount())
      } finally {
        ProcessHandle.of(pid).ifPresent(ProcessHandle::destroyForcibly)
      }
    }
  }

  @OptIn(ExperimentalTestApi::class)
  @HeavyUi
  @Test
  fun webViewHostInvokesRunnerPerAttemptAndReportsResultOnce() = runComposeUiTest {
    val calls = mutableListOf<Pair<String, String>>()
    val results = mutableListOf<JanitorSignInResult>()
    var nextResult: JanitorSignInResult = JanitorSignInResult.Failed(JanitorFailure.Offline)
    val host = DesktopJanitorSignInWebViewHost { loginUrl, apiBaseUrl ->
      calls += loginUrl to apiBaseUrl
      nextResult
    }
    var attempt by mutableIntStateOf(0)

    assertTrue(host.isSupported)
    setContent {
      host.Content(
        loginUrl = LOGIN_URL,
        apiBaseUrl = API_BASE_URL,
        attempt = attempt,
        onResult = results::add,
        modifier = Modifier,
      )
    }
    waitForIdle()
    assertEquals(listOf(LOGIN_URL to API_BASE_URL), calls)
    assertEquals(listOf<JanitorSignInResult>(JanitorSignInResult.Failed(JanitorFailure.Offline)), results)

    nextResult = JanitorSignInResult.SignedIn(JanitorSession(SYNTHETIC_TOKEN, SYNTHETIC_EXPIRES_AT))
    attempt = 1
    waitForIdle()
    assertEquals(2, calls.size)
    assertEquals(
      listOf(
        JanitorSignInResult.Failed(JanitorFailure.Offline),
        JanitorSignInResult.SignedIn(JanitorSession(SYNTHETIC_TOKEN, SYNTHETIC_EXPIRES_AT)),
      ),
      results,
    )
  }
}

private val NoProblemExpected = ProblemLog { message, cause -> throw AssertionError(message, cause) }

private fun fakeHelperCommand(vararg args: String): List<String> {
  val isWindows = System.getProperty("os.name").orEmpty().lowercase().contains("win")
  val javaBin = File(File(System.getProperty("java.home"), "bin"), if (isWindows) "java.exe" else "java").path
  return buildList {
    add(javaBin)
    add("-cp")
    add(System.getProperty("java.class.path"))
    add(FakeDesktopJanitorSignInHelper::class.java.name)
    addAll(args)
  }
}

internal object FakeDesktopJanitorSignInHelper {
  @JvmStatic
  fun main(args: Array<String>) {
    when (args.firstOrNull()) {
      "success" -> {
        println("DevTools listening on ws://127.0.0.1:0")
        println(
          DesktopJanitorSignInProtocol.encode(
            JanitorSignInResult.SignedIn(JanitorSession(SYNTHETIC_TOKEN, SYNTHETIC_EXPIRES_AT)),
          ),
        )
        System.out.flush()
      }
      "failure" -> {
        sendFallbacksToTheApp()
        val result = fallingBackTo(JanitorSignInResult.Failed(JanitorFailure.Offline)) {
          throw UnsatisfiedLinkError(SYNTHETIC_TOKEN)
        }
        println(DesktopJanitorSignInProtocol.encode(result))
      }
      "hang" -> {
        Socket(InetAddress.getLoopbackAddress(), args[1].toInt()).use { socket ->
          socket.getOutputStream().write("${ProcessHandle.current().pid()}\n".toByteArray())
          socket.getOutputStream().flush()
        }
        CountDownLatch(1).await(30, TimeUnit.SECONDS)
      }
    }
  }
}
