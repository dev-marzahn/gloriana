package dev.marzahn.gloriana.logic.janitor

import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.testing.LocalHttpStubServer
import dev.marzahn.gloriana.logic.testing.RecordedHttpRequest
import dev.marzahn.gloriana.logic.testing.StubHttpResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val HIDDEN_CARD_ID = "0d97bea1-eb06-4093-a470-c7945d14a58a"
private const val FIXED_NOW_ISO = "2026-12-13T20:00:00Z"
private const val FIXED_NOW_EPOCH = 1_797_192_000L

class JanitorHiddenDefinitionProbeTest {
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
  fun hiddenDefinitionFailedDeleteStillImportsCharacterWithLeftoverNotice() = runTest {
    val wrapperStore = FileJanitorWrapperStore(LibraryDirectory { directory })
    var deleteAttempted = false

    hiddenDefinitionServer(
      onTargetDelete = {
        deleteAttempted = true
        StubHttpResponse.json("""{"error":"delete failed"}""", status = 500)
      },
    ).use { server ->
      val client = newProbeClient(server.baseUrl, wrapperStore)
      val completed = assertIs<JanitorImportOutcome.Completed>(client.importCard(HIDDEN_CARD_ID, copyAnswer))
      assertTrue(deleteAttempted)
      assertTrue(completed.leftoverChatOnAccount)
      val imported = assertIs<FileImportResult.Imported>(completed.result)
      val stored = lorebooks.chats.characters.character(imported.id)
      assertEquals("Willson Wáng", stored.fields.name)
      assertEquals("Secret Willson personality.", stored.fields.description)
      assertEquals("School gate at dusk.", stored.fields.scenario)
      assertEquals("Welcome to the gate.", stored.fields.firstMessage)
      assertEquals("Example line.", stored.fields.exampleMessages)
      assertNotNull(wrapperStore.read())
    }
  }

  @Test
  fun cancellationDuringGenerateAlphaStillDeletesTemporaryChat() = runBlocking {
    val enteredGenerate = CompletableDeferred<Unit>()
    val releaseGenerate = CountDownLatch(1)
    val deleteSeen = CompletableDeferred<Unit>()

    hiddenDefinitionServer(
      onGenerateAlpha = { req ->
        if (!req.body.contains("chat-dummy")) {
          enteredGenerate.complete(Unit)
          releaseGenerate.await(5, TimeUnit.SECONDS)
        }
        StubHttpResponse.json("""{"messages":[{"role":"system","content":"never"}]}""")
      },
      onTargetDelete = {
        deleteSeen.complete(Unit)
        StubHttpResponse.json("""{"deleted":true}""")
      },
    ).use { server ->
      val client = newProbeClient(server.baseUrl, JanitorWrapperStore.None)
      val job = launch { client.fetchCard(HIDDEN_CARD_ID) }
      withTimeout(5.seconds) { enteredGenerate.await() }
      job.cancelAndJoin()
      releaseGenerate.countDown()
      withTimeout(5.seconds) { deleteSeen.await() }
      assertTrue(server.recorded.any { it.method == "DELETE" && it.path == "/hampter/chats/chat-target" })
    }
  }

  @Test
  fun cleanupGuardMismatchesSkipDeleteAndFlagLeftover() = runTest {
    val badPayloads = listOf(
      { nonce: String ->
        """{"chat":{"id":"chat-target","character_id":"$HIDDEN_CARD_ID","user_id":"u1"},""" +
          """"profile":{"id":"u1"},"chatMessages":[{"is_bot":true,"message":"Hi"},""" +
          """{"is_bot":false,"message":"$nonce"}]}"""
      },
      { nonce: String ->
        """{"chat":{"id":"chat-target","character_id":"$HIDDEN_CARD_ID","created_at":"2020-01-01T00:00:00Z",""" +
          """"user_id":"u1"},"profile":{"id":"u1"},"chatMessages":[{"is_bot":true,"message":"Hi"},""" +
          """{"is_bot":false,"message":"$nonce"}]}"""
      },
      { nonce: String ->
        """{"chat":{"id":"chat-target","character_id":"$HIDDEN_CARD_ID","created_at":"$FIXED_NOW_ISO"},""" +
          """"profile":{"id":"u1"},"chatMessages":[{"is_bot":true,"message":"Hi"},""" +
          """{"is_bot":false,"message":"$nonce"}]}"""
      },
      { nonce: String ->
        """{"chat":{"id":"chat-target","character_id":"$HIDDEN_CARD_ID","created_at":"$FIXED_NOW_ISO",""" +
          """"user_id":"u1"},"profile":{"id":"other-user"},"chatMessages":[{"is_bot":true,"message":"Hi"},""" +
          """{"is_bot":false,"message":"$nonce"}]}"""
      },
      { _: String ->
        """{"chat":{"id":"chat-target","character_id":"$HIDDEN_CARD_ID","created_at":"$FIXED_NOW_ISO",""" +
          """"user_id":"u1"},"profile":{"id":"u1"},"chatMessages":[{"is_bot":true,"message":"Hi"},""" +
          """{"is_bot":false,"message":"wrong-nonce"}]}"""
      },
    )

    val wrapperStore = InMemoryWrapperStore(
      JanitorWrapper("<char_bio>", "</char_bio>", "<char_scen>", "</char_scen>", "<char_ex>", "</char_ex>"),
    )
    for (payloadBuilder in badPayloads) {
      hiddenDefinitionServer(targetChatPayload = payloadBuilder).use { server ->
        val client = newProbeClient(server.baseUrl, wrapperStore)
        val outcome = assertIs<JanitorOutcome.Success<JanitorFetchedCard>>(client.fetchCard(HIDDEN_CARD_ID))
        assertTrue(outcome.value.leftoverChatOnAccount)
        assertFalse(server.recorded.any { it.method == "DELETE" && it.path == "/hampter/chats/chat-target" })
      }
    }
  }

  @Test
  fun missingDummyWrapperCharacterFailsWithUnreadable() = runTest {
    for (status in listOf(404, 410)) {
      hiddenDefinitionServer(
        onDummyCharacter = { StubHttpResponse.json("""{"error":"gone"}""", status = status) },
      ).use { server ->
        val client = newProbeClient(server.baseUrl, JanitorWrapperStore.None)
        val failed = assertIs<JanitorImportOutcome.Failed>(client.importCard(HIDDEN_CARD_ID, copyAnswer))
        assertEquals(JanitorFailure.Unreadable, failed.failure)
        assertFalse(failed.leftoverChatOnAccount)
        assertEquals(emptyList(), lorebooks.chats.characters.repository.characters().first())
      }
    }
  }

  @Test
  fun hiddenDefinitionUsesCachedWrapperWithoutFetchingDummy() = runTest {
    val cached = InMemoryWrapperStore(
      JanitorWrapper("<char_bio>", "</char_bio>", "<char_scen>", "</char_scen>", "<char_ex>", "</char_ex>"),
    )
    hiddenDefinitionServer().use { server ->
      val client = newProbeClient(server.baseUrl, cached)
      val outcome = assertIs<JanitorOutcome.Success<JanitorFetchedCard>>(client.fetchCard(HIDDEN_CARD_ID))
      assertFalse(outcome.value.leftoverChatOnAccount)
      assertFalse(server.recorded.any { it.path.contains(DUMMY_WRAPPER_CHARACTER_ID) })
      assertFalse(server.recorded.any { it.path.contains("chat-dummy") })
      assertTrue(server.recorded.any { it.method == "DELETE" && it.path == "/hampter/chats/chat-target" })
    }
  }

  @Test
  fun hiddenDefinitionRelearnsAfterStaleCachedWrapper() = runTest {
    val stale = InMemoryWrapperStore(
      JanitorWrapper("<stale>", "</stale>", "<stale_s>", "</stale_s>", "<stale_e>", "</stale_e>"),
    )
    hiddenDefinitionServer().use { server ->
      val client = newProbeClient(server.baseUrl, stale)
      val outcome = assertIs<JanitorOutcome.Success<JanitorFetchedCard>>(client.fetchCard(HIDDEN_CARD_ID))
      assertFalse(outcome.value.leftoverChatOnAccount)
      assertTrue(server.recorded.any { it.path == "/hampter/characters/$DUMMY_WRAPPER_CHARACTER_ID" })
      assertEquals("<char_bio>", stale.read()?.descriptionOpen)
    }
  }

  @Test
  fun hiddenDefinitionDummyChatDeleteFailureFlagsLeftover() = runTest {
    hiddenDefinitionServer(
      onDummyDelete = { StubHttpResponse.json("""{"error":"cannot delete dummy"}""", status = 500) },
    ).use { server ->
      val client = newProbeClient(server.baseUrl, JanitorWrapperStore.None)
      val completed = assertIs<JanitorImportOutcome.Completed>(client.importCard(HIDDEN_CARD_ID, copyAnswer))
      assertTrue(completed.leftoverChatOnAccount)
      val imported = assertIs<FileImportResult.Imported>(completed.result)
      assertEquals("Willson Wáng", lorebooks.chats.characters.character(imported.id).fields.name)
      assertTrue(server.recorded.any { it.method == "DELETE" && it.path == "/hampter/chats/chat-target" })
      assertTrue(server.recorded.any { it.method == "DELETE" && it.path == "/hampter/chats/chat-dummy" })
    }
  }

  @Test
  fun hiddenDefinitionDeleteNotFoundTreatsChatAsAlreadyGone() = runTest {
    hiddenDefinitionServer(
      onTargetDelete = { StubHttpResponse.json("""{"error":"not found"}""", status = 404) },
      onDummyDelete = { StubHttpResponse.json("""{"error":"gone"}""", status = 410) },
    ).use { server ->
      val client = newProbeClient(server.baseUrl, JanitorWrapperStore.None)
      val completed = assertIs<JanitorImportOutcome.Completed>(client.importCard(HIDDEN_CARD_ID, copyAnswer))
      assertFalse(completed.leftoverChatOnAccount)
      assertIs<FileImportResult.Imported>(completed.result)
    }
  }

  @Test
  fun hiddenDefinitionExtractionFailureWithLeftoverReportsBoth() = runTest {
    hiddenDefinitionServer(
      onGenerateAlpha = { StubHttpResponse.json("""{"error":"upstream failed"}""", status = 500) },
      onTargetDelete = { StubHttpResponse.json("""{"error":"delete failed"}""", status = 500) },
    ).use { server ->
      val client = newProbeClient(server.baseUrl, JanitorWrapperStore.None)
      val failed = assertIs<JanitorImportOutcome.Failed>(client.importCard(HIDDEN_CARD_ID, copyAnswer))
      assertEquals(500, assertIs<JanitorFailure.HostError>(failed.failure).status)
      assertTrue(failed.leftoverChatOnAccount)
      assertEquals(emptyList(), lorebooks.chats.characters.repository.characters().first())
    }
  }

  private val copyAnswer = AlreadyInLibraryQuestion { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy) }

  private fun newProbeClient(baseUrl: String, wrapperStore: JanitorWrapperStore): JanitorClient = JanitorClient(
    clients = OkHttpJanitorClients(),
    switches = settingsMap(
      JanitorDebugSetting.ApiBaseUrl to baseUrl,
      JanitorDebugSetting.AvatarBaseUrl to baseUrl,
    ),
    sessions = signedInProvider("jwt-hidden"),
    wrapperStore = wrapperStore,
    characters = lorebooks.chats.characters.repository,
    clock = UpdatedAtClock(object : Clock {
      override fun now(): Instant = Instant.fromEpochSeconds(FIXED_NOW_EPOCH)
    }),
  )

  private fun hiddenDefinitionServer(
    onDummyCharacter: (() -> StubHttpResponse)? = null,
    targetChatPayload: ((String) -> String)? = null,
    onGenerateAlpha: ((RecordedHttpRequest) -> StubHttpResponse)? = null,
    onTargetDelete: () -> StubHttpResponse = { StubHttpResponse.json("""{"deleted":true}""") },
    onDummyDelete: () -> StubHttpResponse = { StubHttpResponse.json("""{"deleted":true}""") },
  ): LocalHttpStubServer {
    val hiddenFixture = janitorFixture("card_hidden_def.json")
    val dummyCard = """{"id":"$DUMMY_WRAPPER_CHARACTER_ID","name":"Dummy","personality":"DUMMY_PERS",""" +
      """"scenario":"DUMMY_SCEN","example_dialogs":"DUMMY_EX","showdefinition":true,"allow_proxy":true}"""
    var nonceSent = ""
    val routes = mapOf<Pair<String, String>, (RecordedHttpRequest) -> StubHttpResponse>(
      ("GET" to "/hampter/characters/$HIDDEN_CARD_ID") to { StubHttpResponse.json(hiddenFixture) },
      ("GET" to "/hampter/characters/$DUMMY_WRAPPER_CHARACTER_ID") to {
        onDummyCharacter?.invoke() ?: StubHttpResponse.json(dummyCard)
      },
      ("POST" to "/hampter/chats") to { req ->
        val charId = janitorJson.parseToJsonElement(req.body).jsonObject["character_id"]?.jsonPrimitive?.content
        val chatId = if (charId == DUMMY_WRAPPER_CHARACTER_ID) "chat-dummy" else "chat-target"
        StubHttpResponse.json("""{"chatId":"$chatId"}""")
      },
      ("GET" to "/hampter/chats/chat-target") to {
        val body = targetChatPayload?.invoke(nonceSent)
          ?: """{"chat":{"id":"chat-target","character_id":"$HIDDEN_CARD_ID","created_at":"$FIXED_NOW_ISO",""" +
            """"user_id":"u1"},"profile":{"id":"u1"},"chatMessages":[{"is_bot":true,""" +
            """"message":"Welcome to the gate."},{"is_bot":false,"message":"$nonceSent"}]}"""
        StubHttpResponse.json(body)
      },
      ("GET" to "/hampter/chats/chat-dummy") to {
        StubHttpResponse.json(
          """{"chat":{"id":"chat-dummy","character_id":"$DUMMY_WRAPPER_CHARACTER_ID",""" +
            """"created_at":"$FIXED_NOW_ISO","user_id":"u1"},"profile":{"id":"u1"},""" +
            """"chatMessages":[{"is_bot":false,"message":"$nonceSent"}]}""",
        )
      },
      ("POST" to "/generateAlpha") to { req ->
        onGenerateAlpha?.invoke(req) ?: defaultGenerateAlpha(req)
      },
      ("DELETE" to "/hampter/chats/chat-dummy") to { onDummyDelete() },
      ("DELETE" to "/hampter/chats/chat-target") to { onTargetDelete() },
    )
    return LocalHttpStubServer { req ->
      when {
        req.method == "POST" && req.path.endsWith("/messages") -> {
          nonceSent = janitorJson.parseToJsonElement(req.body).jsonObject["message"]?.jsonPrimitive?.content.orEmpty()
          StubHttpResponse.json("""{"ok":true}""")
        }
        req.path.startsWith("/bot-avatars/") -> StubHttpResponse.bytes(minimalPngBytes(), "image/jpeg")
        else -> routes[req.method to req.path]?.invoke(req) ?: StubHttpResponse.json("{}", status = 404)
      }
    }
  }

  private fun defaultGenerateAlpha(req: RecordedHttpRequest): StubHttpResponse {
    val sys = if (req.body.contains("chat-dummy")) {
      "<char_bio>DUMMY_PERS</char_bio><char_scen>DUMMY_SCEN</char_scen><char_ex>DUMMY_EX</char_ex>"
    } else {
      "<char_bio>Secret Willson personality.</char_bio>" +
        "<char_scen>School gate at dusk.</char_scen><char_ex>Example line.</char_ex>"
    }
    return StubHttpResponse.json("""{"messages":[{"role":"system","content":${JsonPrimitive(sys)}}]}""")
  }
}

private class InMemoryWrapperStore(private var current: JanitorWrapper? = null) : JanitorWrapperStore {
  override fun read(): JanitorWrapper? = current

  override fun write(wrapper: JanitorWrapper) {
    current = wrapper
  }
}
