package dev.marzahn.gloriana.desktop.janitor

import dev.marzahn.gloriana.desktop.di.desktopAppModule
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.assets.CacheDirectory
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.debug.DebugSetting
import dev.marzahn.gloriana.logic.debug.DebugSignal
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.janitor.JanitorClient
import dev.marzahn.gloriana.logic.janitor.JanitorDebugSetting
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorList
import dev.marzahn.gloriana.logic.janitor.JanitorOutcome
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionCoordinator
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInOutcome
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorWebStorage
import dev.marzahn.gloriana.logic.keys.DeviceKeyStore
import dev.marzahn.gloriana.logic.keys.KeyFileResult
import dev.marzahn.gloriana.logic.keys.KeychainKeyStore
import dev.marzahn.gloriana.logic.keys.KeychainSecret
import dev.marzahn.gloriana.logic.keys.KeychainWrite
import dev.marzahn.gloriana.logic.keys.OsKeychain
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.testing.LocalHttpStubServer
import dev.marzahn.gloriana.logic.testing.StubHttpResponse
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInWebViewHost
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.stream.Collectors
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogManager
import java.util.logging.LogRecord
import java.util.logging.SimpleFormatter
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TOKEN_MARKER = "desktop-janitor-secret-8f3a9d2c7e1b"
private const val FUTURE_EXPIRES_AT = 4_102_444_800L
private const val EXPIRED_AT = 1_000_000_000L

private val TINY_PNG = byteArrayOf(
  0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
)

private const val LIST_RESPONSE_JSON = """
{
  "data": [
    {
      "id": "char-desktop-1",
      "name": "Lyra",
      "creator_name": "Maker",
      "creator_id": "creator-1",
      "description": "Public preview description",
      "avatar": "lyra.png",
      "tags": [{"id": 1, "name": "Fantasy"}],
      "custom_tags": ["Story"],
      "is_nsfw": false,
      "total_tokens": 120,
      "stats": {"chat": 5, "message": 40}
    }
  ],
  "page": 1,
  "size": 34,
  "total": 1,
  "filtered_total": 1,
  "pagination_limit": 10000,
  "total_relation": "eq"
}
"""

private const val CARD_RESPONSE_JSON = """
{
  "id": "char-desktop-1",
  "name": "Lyra",
  "creator_name": "Maker",
  "creator_id": "creator-1",
  "description": "Creator note",
  "avatar": "lyra.png",
  "personality": "Warm and curious guide.",
  "scenario": "A quiet observatory.",
  "first_message": "Welcome in.",
  "first_messages": ["Welcome in."],
  "example_dialogs": "",
  "tags": [{"id": 1, "name": "Fantasy"}],
  "custom_tags": [],
  "showdefinition": true,
  "allow_proxy": true,
  "scripts": []
}
"""

class DesktopJanitorSignInAdapterTest {
  @TempDir
  lateinit var tempDir: Path

  @Test
  fun desktopModuleBindsSupportedSignInHostAndWebStorage() {
    val koinApp = startDesktopTestApp(
      apiBaseUrl = "http://127.0.0.1:1",
      avatarBaseUrl = "http://127.0.0.1:2",
    )
    try {
      val host = koinApp.koin.get<JanitorSignInWebViewHost>()
      val storage = koinApp.koin.get<JanitorWebStorage>()
      assertTrue(host.isSupported)
      assertIs<DesktopJanitorSignInWebViewHost>(host)
      assertIs<DesktopJanitorWebStorage>(storage)
    } finally {
      closeDesktopTestApp(koinApp)
    }
  }

  @Test
  fun signInServesSharedCatalogIsolatesAvatarHostNeverLogsTokenAndSignOutClearsSession() = runTest {
    val apiServer = startCatalogApiServer()
    val avatarServer = LocalHttpStubServer { req ->
      if (req.path == "/bot-avatars/lyra.png") {
        StubHttpResponse.bytes(TINY_PNG, contentType = "image/png")
      } else {
        StubHttpResponse.json("""{"error":"not found"}""", status = 404)
      }
    }

    val koinApp = startDesktopTestApp(apiServer.baseUrl, avatarServer.baseUrl)
    try {
      val coordinator = koinApp.koin.get<JanitorSessionCoordinator>()
      val client = koinApp.koin.get<JanitorClient>()
      val processes = koinApp.koin.get<DesktopJanitorSignInProcesses>()
      val destroyedCount = AtomicInteger(0)
      trackSyntheticProcess(processes, destroyedCount)

      val output = captureAllOutput {
        assertFalse(coordinator.isSignedIn())
        assertEquals(
          JanitorOutcome.Failed(JanitorFailure.NeedsSignIn),
          client.list(JanitorList.Following, page = 1),
        )
        assertEquals(
          JanitorSignInOutcome.SignedIn,
          coordinator.completeSignIn(JanitorSignInResult.SignedIn(JanitorSession(TOKEN_MARKER, FUTURE_EXPIRES_AT))),
        )
        assertTrue(coordinator.isSignedIn())
        assertEquals(1, destroyedCount.get())

        assertIs<JanitorOutcome.Success<*>>(client.list(JanitorList.Following, page = 1))
        assertIs<JanitorOutcome.Success<*>>(client.search("lyra", page = 1))
        assertIs<JanitorOutcome.Success<*>>(client.fetchCard("char-desktop-1"))
        assertAvatarHostIsolated(avatarServer)
        assertSessionSealedAtRest()

        trackSyntheticProcess(processes, destroyedCount)
        assertEquals(KeyFileResult.Done, coordinator.signOut())
        assertEquals(2, destroyedCount.get())
        assertFalse(coordinator.isSignedIn())
        assertFalse(Files.exists(libraryDir().resolve("keys").resolve("janitor-key.json")))
        assertFalse(Files.exists(libraryDir().resolve("keys").resolve("janitor-session.json")))

        apiServer.recorded.clear()
        assertIs<JanitorOutcome.Success<*>>(client.list(JanitorList.Trending24h, page = 1))
        assertTrue(apiServer.recorded.all { it.authorization == null })
        assertEquals(
          JanitorOutcome.Failed(JanitorFailure.NeedsSignIn),
          client.list(JanitorList.Following, page = 1),
        )
      }
      assertFalse(output.contains(TOKEN_MARKER))
    } finally {
      closeDesktopTestApp(koinApp)
      apiServer.close()
      avatarServer.close()
    }
  }

  private fun startCatalogApiServer(): LocalHttpStubServer = LocalHttpStubServer { req ->
    val needsAuth = req.path == "/hampter/characters" &&
      (req.query?.contains("following=true") == true || req.query?.contains("search=") == true)
    when {
      needsAuth -> if (req.authorization == "Bearer $TOKEN_MARKER") {
        StubHttpResponse.json(LIST_RESPONSE_JSON)
      } else {
        StubHttpResponse.json("""{"error":"unauthorized"}""", status = 401)
      }
      req.path == "/hampter/characters" -> StubHttpResponse.json(LIST_RESPONSE_JSON)
      req.path == "/hampter/characters/char-desktop-1" -> if (req.authorization == "Bearer $TOKEN_MARKER") {
        StubHttpResponse.json(CARD_RESPONSE_JSON)
      } else {
        StubHttpResponse.json("""{"error":"unauthorized"}""", status = 401)
      }
      else -> StubHttpResponse.json("""{"error":"not found"}""", status = 404)
    }
  }

  private fun trackSyntheticProcess(processes: DesktopJanitorSignInProcesses, counter: AtomicInteger) {
    processes.track(
      object : ManagedSignInProcess {
        override fun destroy() {
          counter.incrementAndGet()
        }
      },
    )
  }

  private fun assertAvatarHostIsolated(avatarServer: LocalHttpStubServer) {
    assertTrue(avatarServer.recorded.isNotEmpty())
    avatarServer.recorded.forEach { request ->
      assertNull(request.authorization)
      assertFalse(request.body.contains(TOKEN_MARKER))
    }
  }

  private fun assertSessionSealedAtRest() {
    val keyFile = libraryDir().resolve("keys").resolve("janitor-key.json")
    val sessionFile = libraryDir().resolve("keys").resolve("janitor-session.json")
    assertTrue(Files.isRegularFile(keyFile))
    assertTrue(Files.isRegularFile(sessionFile))
    assertEquals(emptyList(), filesHoldingMarker(libraryDir(), TOKEN_MARKER))
  }

  @Test
  fun cancelAndExpiryLeaveUsableSignedOutCatalog() = runTest {
    val apiServer = LocalHttpStubServer { req ->
      if (req.path == "/hampter/characters" && req.query?.contains("following=true") == true) {
        StubHttpResponse.json("""{"error":"unauthorized"}""", status = 401)
      } else {
        StubHttpResponse.json(LIST_RESPONSE_JSON)
      }
    }
    val avatarServer = LocalHttpStubServer { StubHttpResponse.bytes(TINY_PNG) }
    val koinApp = startDesktopTestApp(apiServer.baseUrl, avatarServer.baseUrl)
    try {
      val coordinator = koinApp.koin.get<JanitorSessionCoordinator>()
      val client = koinApp.koin.get<JanitorClient>()
      val processes = koinApp.koin.get<DesktopJanitorSignInProcesses>()
      val destroyedOnCancel = AtomicInteger(0)
      processes.track(object : ManagedSignInProcess {
        override fun destroy() {
          destroyedOnCancel.incrementAndGet()
        }
      })

      assertEquals(JanitorSignInOutcome.Cancelled, coordinator.completeSignIn(JanitorSignInResult.Cancelled))
      assertEquals(1, destroyedOnCancel.get())
      assertFalse(coordinator.isSignedIn())
      assertIs<JanitorOutcome.Success<*>>(client.list(JanitorList.Trending24h, page = 1))
      assertEquals(
        JanitorOutcome.Failed(JanitorFailure.NeedsSignIn),
        client.list(JanitorList.Following, page = 1),
      )

      assertEquals(
        JanitorSignInOutcome.SignedIn,
        coordinator.completeSignIn(JanitorSignInResult.SignedIn(JanitorSession(TOKEN_MARKER, EXPIRED_AT))),
      )
      assertEquals(
        JanitorOutcome.Failed(JanitorFailure.NeedsSignIn),
        client.list(JanitorList.Following, page = 1),
      )
      assertEquals(KeyFileResult.Done, coordinator.signOut())
      assertFalse(coordinator.isSignedIn())
      assertIs<JanitorOutcome.Success<*>>(client.list(JanitorList.Popular, page = 1))
    } finally {
      closeDesktopTestApp(koinApp)
      apiServer.close()
      avatarServer.close()
    }
  }

  private fun libraryDir(): Path = tempDir.resolve("library")

  private fun startDesktopTestApp(apiBaseUrl: String, avatarBaseUrl: String): KoinApplication {
    val switches = object : DebugSwitches {
      override fun isOn(switch: DebugSwitch): Boolean = false

      override fun take(signal: DebugSignal): Boolean = false

      override fun string(setting: DebugSetting): String? = when (setting) {
        JanitorDebugSetting.ApiBaseUrl -> apiBaseUrl
        JanitorDebugSetting.AvatarBaseUrl -> avatarBaseUrl
        else -> null
      }
    }
    val overrides = module {
      single<LibraryDirectory> { LibraryDirectory { libraryDir() } }
      single<CacheDirectory> { CacheDirectory { tempDir.resolve("cache") } }
      single<DeviceKeyStore> { KeychainKeyStore(InMemoryOsKeychain()) }
      single<DebugSwitches> { switches }
    }
    return koinApplication {
      allowOverride(true)
      modules(desktopAppModule, overrides)
    }
  }

  private fun closeDesktopTestApp(koinApp: KoinApplication) {
    runBlocking {
      koinApp.koin.getOrNull<ApplicationScope>()?.coroutineContext?.job?.cancelAndJoin()
    }
    koinApp.koin.getOrNull<GlorianaDatabase>()?.close()
    koinApp.close()
  }
}

private class InMemoryOsKeychain : OsKeychain {
  private val entries = ConcurrentHashMap<String, ByteArray>()

  override fun read(account: String): KeychainSecret =
    entries[account]?.let { KeychainSecret.Found(it.copyOf()) } ?: KeychainSecret.NotFound(confirmed = true)

  override fun write(account: String, secret: ByteArray): KeychainWrite {
    entries[account] = secret.copyOf()
    return KeychainWrite.Written
  }

  override fun delete(account: String) {
    entries.remove(account)
  }
}

private fun filesHoldingMarker(root: Path, marker: String): List<Path> {
  if (!Files.exists(root)) return emptyList()
  val encodings = listOf(
    marker.toByteArray(Charsets.UTF_8),
    marker.toByteArray(Charsets.UTF_16LE),
    marker.toByteArray(Charsets.UTF_16BE),
  )
  return Files.walk(root).use { stream ->
    stream.filter { it.isRegularFile() }.filter { path ->
      val bytes = path.readBytes()
      encodings.any { needle -> containsBytes(bytes, needle) }
    }.collect(Collectors.toList())
  }
}

private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean =
  needle.isNotEmpty() &&
    haystack.size >= needle.size &&
    (0..(haystack.size - needle.size)).any { start ->
      needle.indices.all { i -> haystack[start + i] == needle[i] }
    }

private suspend fun captureAllOutput(block: suspend () -> Unit): String {
  val originalOut = System.out
  val originalErr = System.err
  val outBytes = ByteArrayOutputStream()
  val errBytes = ByteArrayOutputStream()
  val logText = StringBuilder()
  val rootLogger = LogManager.getLogManager().getLogger("")
  val formatter = SimpleFormatter()
  val handler = object : Handler() {
    override fun publish(record: LogRecord) {
      logText.append(formatter.format(record))
    }

    override fun flush() = Unit

    override fun close() = Unit
  }.apply { level = Level.ALL }

  System.setOut(PrintStream(outBytes, true, Charsets.UTF_8))
  System.setErr(PrintStream(errBytes, true, Charsets.UTF_8))
  rootLogger.addHandler(handler)
  try {
    block()
  } finally {
    rootLogger.removeHandler(handler)
    System.setOut(originalOut)
    System.setErr(originalErr)
  }
  return outBytes.toString(Charsets.UTF_8) + errBytes.toString(Charsets.UTF_8) + logText.toString()
}
