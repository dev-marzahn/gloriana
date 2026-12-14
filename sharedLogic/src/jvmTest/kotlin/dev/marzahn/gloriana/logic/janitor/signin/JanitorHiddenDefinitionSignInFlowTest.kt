package dev.marzahn.gloriana.logic.janitor.signin

import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.debug.DebugSetting
import dev.marzahn.gloriana.logic.debug.DebugSignal
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.janitor.DUMMY_WRAPPER_CHARACTER_ID
import dev.marzahn.gloriana.logic.janitor.FileJanitorWrapperStore
import dev.marzahn.gloriana.logic.janitor.JanitorClient
import dev.marzahn.gloriana.logic.janitor.JanitorDebugSetting
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorImportOutcome
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.OkHttpJanitorClients
import dev.marzahn.gloriana.logic.janitor.janitorJson
import dev.marzahn.gloriana.logic.keys.KeyFileResult
import dev.marzahn.gloriana.logic.keys.Vaults
import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.testing.LocalHttpStubServer
import dev.marzahn.gloriana.logic.testing.RecordedHttpRequest
import dev.marzahn.gloriana.logic.testing.StubHttpResponse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private const val HIDDEN_FIXTURE_ID = "0d97bea1-eb06-4093-a470-c7945d14a58a"
private const val FIXED_NOW_ISO = "2026-12-13T20:00:00Z"
private const val FIXED_NOW_EPOCH = 1_797_192_000L
private const val SECRET_BEARER_TOKEN = "jwt-hidden-def-secret-6a7b8c9d"

class JanitorHiddenDefinitionSignInFlowTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var lorebooks: LorebookLibrary

  @BeforeEach
  fun open() {
    lorebooks = LorebookLibrary(directory)
  }

  @AfterEach
  fun close() = lorebooks.close()

  @Test
  fun signedInHiddenCardImportsWithDefinitionCleansUpAccountChatsAndIsolatesToken() = runTest {
    val vaults = Vaults(directory)
    val vault = vaults.start()
    val store = JanitorSessionStore(vault)
    val session = JanitorSession(SECRET_BEARER_TOKEN, FIXED_NOW_EPOCH + 3600)
    val coordinator = JanitorSessionCoordinator(NoOpJanitorWebStorage, store)
    assertEquals(JanitorSignInOutcome.SignedIn, coordinator.completeSignIn(JanitorSignInResult.SignedIn(session)))

    val avatarAuthHeaders = CopyOnWriteArrayList<String?>()
    val createdChats = linkedSetOf<String>()
    val deletedChats = linkedSetOf<String>()

    LocalHttpStubServer { req ->
      avatarAuthHeaders.add(req.authorization)
      StubHttpResponse.bytes(
        byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A),
        contentType = "image/png",
      )
    }.use { avatarServer ->
      hiddenFlowServer(createdChats, deletedChats).use { apiServer ->
        val client = buildClient(apiServer.baseUrl, avatarServer.baseUrl, store)
        val outcome = assertIs<JanitorImportOutcome.Completed>(
          client.importCard(HIDDEN_FIXTURE_ID, copyOnly),
        )
        assertFalse(outcome.leftoverChatOnAccount)
        val imported = assertIs<FileImportResult.Imported>(outcome.result)
        val stored = lorebooks.chats.characters.character(imported.id)
        assertEquals("Willson Wáng", stored.fields.name)
        assertEquals("Secret Willson personality.", stored.fields.description)
        assertEquals("School gate at dusk.", stored.fields.scenario)
        assertEquals("Welcome to the gate.", stored.fields.firstMessage)
        assertEquals("Example line.", stored.fields.exampleMessages)

        assertEquals(setOf("chat-target", "chat-dummy"), createdChats)
        assertEquals(createdChats, deletedChats)
        assertTrue(avatarAuthHeaders.isNotEmpty())
        assertTrue(avatarAuthHeaders.all { it == null })
      }
    }
  }

  @Test
  fun signedOutHiddenCardSaysNeedsSignInAndStoresNothing() = runTest {
    val vault = Vaults(directory).start()
    val store = JanitorSessionStore(vault)
    val createdChats = linkedSetOf<String>()
    val deletedChats = linkedSetOf<String>()

    hiddenFlowServer(createdChats, deletedChats).use { apiServer ->
      val client = buildClient(apiServer.baseUrl, apiServer.baseUrl, store)
      val outcome = assertIs<JanitorImportOutcome.Failed>(client.importCard(HIDDEN_FIXTURE_ID, copyOnly))
      assertEquals(JanitorFailure.NeedsSignIn, outcome.failure)
      assertTrue(createdChats.isEmpty())
      assertTrue(lorebooks.chats.characters.repository.characters().first().isEmpty())
    }
  }

  @Test
  fun expiredSessionHiddenCardSaysNeedsSignInAndStoresNothing() = runTest {
    val vault = Vaults(directory).start()
    val store = JanitorSessionStore(vault)
    val expiredSession = JanitorSession(SECRET_BEARER_TOKEN, FIXED_NOW_EPOCH - 10)
    val coordinator = JanitorSessionCoordinator(NoOpJanitorWebStorage, store)
    assertEquals(
      JanitorSignInOutcome.SignedIn,
      coordinator.completeSignIn(JanitorSignInResult.SignedIn(expiredSession)),
    )

    var requests = 0
    LocalHttpStubServer {
      requests++
      StubHttpResponse.json("""{"error":"should not be called"}""", status = 500)
    }.use { apiServer ->
      val client = buildClient(apiServer.baseUrl, apiServer.baseUrl, store)
      val outcome = assertIs<JanitorImportOutcome.Failed>(client.importCard(HIDDEN_FIXTURE_ID, copyOnly))
      assertEquals(JanitorFailure.NeedsSignIn, outcome.failure)
      assertEquals(0, requests)
      assertTrue(lorebooks.chats.characters.repository.characters().first().isEmpty())
    }
  }

  @Test
  fun signOutRemovesSessionSoHiddenCardNeedsSignInAgainAndErrorsScrubToken() = runTest {
    val vault = Vaults(directory).start()
    val store = JanitorSessionStore(vault)
    val session = JanitorSession(SECRET_BEARER_TOKEN, FIXED_NOW_EPOCH + 3600)
    val coordinator = JanitorSessionCoordinator(NoOpJanitorWebStorage, store)
    assertEquals(JanitorSignInOutcome.SignedIn, coordinator.completeSignIn(JanitorSignInResult.SignedIn(session)))

    LocalHttpStubServer {
      StubHttpResponse.json("""{"error":"leaked $SECRET_BEARER_TOKEN"}""", status = 500)
    }.use { apiServer ->
      val client = buildClient(apiServer.baseUrl, apiServer.baseUrl, store)
      val failed = assertIs<JanitorImportOutcome.Failed>(client.importCard(HIDDEN_FIXTURE_ID, copyOnly))
      val hostError = assertIs<JanitorFailure.HostError>(failed.failure)
      assertFalse(hostError.detail.contains(SECRET_BEARER_TOKEN))
    }

    assertEquals(KeyFileResult.Done, coordinator.signOut())
    LocalHttpStubServer {
      StubHttpResponse.json("""{"error":"should not be called"}""", status = 500)
    }.use { apiServer ->
      val client = buildClient(apiServer.baseUrl, apiServer.baseUrl, store)
      val outcome = assertIs<JanitorImportOutcome.Failed>(client.importCard(HIDDEN_FIXTURE_ID, copyOnly))
      assertEquals(JanitorFailure.NeedsSignIn, outcome.failure)
      assertFalse(Files.exists(directory.resolve("keys").resolve("janitor-session.json")))
      assertTrue(lorebooks.chats.characters.repository.characters().first().isEmpty())
    }
  }

  private fun buildClient(apiBase: String, avatarBase: String, store: JanitorSessionStore): JanitorClient {
    val switches = object : DebugSwitches {
      override fun isOn(switch: DebugSwitch): Boolean = false

      override fun take(signal: DebugSignal): Boolean = false

      override fun string(setting: DebugSetting): String? = when (setting) {
        JanitorDebugSetting.ApiBaseUrl -> apiBase
        JanitorDebugSetting.AvatarBaseUrl -> avatarBase
        else -> null
      }
    }
    val clock = UpdatedAtClock(
      object : Clock {
        override fun now(): Instant = Instant.fromEpochSeconds(FIXED_NOW_EPOCH)
      },
    )
    return JanitorClient(
      clients = OkHttpJanitorClients(),
      switches = switches,
      sessions = store,
      wrapperStore = FileJanitorWrapperStore(LibraryDirectory { directory }),
      characters = lorebooks.chats.characters.repository,
      clock = clock,
    )
  }

  private fun hiddenFlowServer(
    createdChats: MutableSet<String>,
    deletedChats: MutableSet<String>,
  ): LocalHttpStubServer {
    val nonces = mutableMapOf<String, String>()
    val hiddenFixture = readFixture("card_hidden_def.json")
    return LocalHttpStubServer { req: RecordedHttpRequest ->
      if (req.authorization != "Bearer $SECRET_BEARER_TOKEN") {
        StubHttpResponse.json("""{"error":"unauthorized"}""", status = 401)
      } else {
        routeHiddenFlowRequest(req, hiddenFixture, nonces, createdChats, deletedChats)
      }
    }
  }

  private fun routeHiddenFlowRequest(
    req: RecordedHttpRequest,
    hiddenFixture: String,
    nonces: MutableMap<String, String>,
    createdChats: MutableSet<String>,
    deletedChats: MutableSet<String>,
  ): StubHttpResponse = when (req.method) {
    "GET" -> routeGet(req, hiddenFixture, nonces)
    "POST" -> routePost(req, nonces, createdChats)
    "DELETE" -> routeDelete(req, deletedChats)
    else -> StubHttpResponse.json("""{"error":"unexpected ${req.method} ${req.path}"}""", status = 404)
  }

  private fun routeGet(
    req: RecordedHttpRequest,
    hiddenFixture: String,
    nonces: Map<String, String>,
  ): StubHttpResponse = when {
    req.path == "/hampter/characters/$HIDDEN_FIXTURE_ID" -> StubHttpResponse.json(hiddenFixture)
    req.path == "/hampter/characters/$DUMMY_WRAPPER_CHARACTER_ID" -> StubHttpResponse.json(dummyCharacterJson())
    req.path.startsWith("/hampter/chats/") -> handleGetChat(req, nonces)
    else -> StubHttpResponse.json("""{"error":"unexpected GET ${req.path}"}""", status = 404)
  }

  private fun routePost(
    req: RecordedHttpRequest,
    nonces: MutableMap<String, String>,
    createdChats: MutableSet<String>,
  ): StubHttpResponse = when {
    req.path == "/hampter/chats" -> handleCreateChat(req, createdChats)
    req.path.endsWith("/messages") -> handlePostMessage(req, nonces)
    req.path == "/generateAlpha" -> handleGenerateAlpha(req)
    else -> StubHttpResponse.json("""{"error":"unexpected POST ${req.path}"}""", status = 404)
  }

  private fun routeDelete(req: RecordedHttpRequest, deletedChats: MutableSet<String>): StubHttpResponse =
    if (req.path.startsWith("/hampter/chats/")) {
      deletedChats.add(req.path.removePrefix("/hampter/chats/"))
      StubHttpResponse.json("""{"deleted":true}""")
    } else {
      StubHttpResponse.json("""{"error":"unexpected DELETE ${req.path}"}""", status = 404)
    }

  private fun handleCreateChat(req: RecordedHttpRequest, createdChats: MutableSet<String>): StubHttpResponse {
    val charId = janitorJson.parseToJsonElement(req.body).jsonObject["character_id"]!!.jsonPrimitive.content
    val chatId = if (charId == DUMMY_WRAPPER_CHARACTER_ID) "chat-dummy" else "chat-target"
    createdChats.add(chatId)
    return StubHttpResponse.json("""{"chatId":"$chatId"}""")
  }

  private fun handlePostMessage(req: RecordedHttpRequest, nonces: MutableMap<String, String>): StubHttpResponse {
    val chatId = req.path.removePrefix("/hampter/chats/").removeSuffix("/messages")
    val nonce = janitorJson.parseToJsonElement(req.body).jsonObject["message"]!!.jsonPrimitive.content
    nonces[chatId] = nonce
    return StubHttpResponse.json("""{"ok":true}""")
  }

  private fun handleGetChat(req: RecordedHttpRequest, nonces: Map<String, String>): StubHttpResponse {
    val chatId = req.path.removePrefix("/hampter/chats/")
    val charId = if (chatId == "chat-dummy") DUMMY_WRAPPER_CHARACTER_ID else HIDDEN_FIXTURE_ID
    val greeting = if (chatId == "chat-dummy") "Dummy greeting." else "Welcome to the gate."
    return StubHttpResponse.json(chatPayloadJson(chatId, charId, greeting, nonces[chatId].orEmpty()))
  }

  private fun handleGenerateAlpha(req: RecordedHttpRequest): StubHttpResponse {
    val systemContent = if (req.body.contains("chat-dummy")) {
      "<char_persona>DUMMY_PERSONALITY_TOKEN</char_persona>\n" +
        "<scenario>DUMMY_SCENARIO_TOKEN</scenario>\n" +
        "<example_dialogs>DUMMY_EXAMPLE_TOKEN</example_dialogs>"
    } else {
      "<char_persona>Secret Willson personality.</char_persona>\n" +
        "<scenario>School gate at dusk.</scenario>\n" +
        "<example_dialogs>Example line.</example_dialogs>"
    }
    return StubHttpResponse.json("""{"messages":[{"role":"system","content":${JsonPrimitive(systemContent)}}]}""")
  }

  private fun dummyCharacterJson(): String = """
    {
      "id": "$DUMMY_WRAPPER_CHARACTER_ID",
      "name": "Dummy",
      "description": "Dummy",
      "creator_id": "dummy",
      "creator_name": "Dummy",
      "showdefinition": true,
      "allow_proxy": true,
      "personality": "DUMMY_PERSONALITY_TOKEN",
      "scenario": "DUMMY_SCENARIO_TOKEN",
      "first_message": "Dummy greeting.",
      "example_dialogs": "DUMMY_EXAMPLE_TOKEN"
    }
  """.trimIndent()

  private fun chatPayloadJson(chatId: String, charId: String, greeting: String, nonce: String): String = """
    {
      "chat": {
        "id": "$chatId",
        "character_id": "$charId",
        "user_id": "user-test-1",
        "created_at": "$FIXED_NOW_ISO"
      },
      "profile": { "id": "user-test-1" },
      "chatMessages": [
        { "is_bot": true, "message": "$greeting" },
        { "is_bot": false, "message": "$nonce" }
      ]
    }
  """.trimIndent()

  private fun readFixture(name: String): String {
    val stream = checkNotNull(javaClass.getResourceAsStream("/janitor/$name")) { "missing fixture $name" }
    return stream.use { it.readBytes().decodeToString() }
  }
}

private val copyOnly = AlreadyInLibraryQuestion { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy, false) }
