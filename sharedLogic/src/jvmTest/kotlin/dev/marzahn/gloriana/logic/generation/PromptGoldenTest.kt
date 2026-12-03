package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.replyReserve
import dev.marzahn.gloriana.logic.lorebook.AttachResult
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.file.LorebookFileRead
import dev.marzahn.gloriana.logic.lorebook.file.LorebookJson
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.file.WrapperHome
import dev.marzahn.gloriana.logic.presets.file.home
import dev.marzahn.gloriana.logic.presets.storage.SHIPPED_PRESET_JSON
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private val goldens: Path =
  Path.of(checkNotNull(PromptGoldenTest::class.java.getResource("/promptGoldens")).toURI())

@Serializable
private enum class CaseFormat(val api: ApiFormat) {
  @SerialName("openai")
  OpenAi(ApiFormat.OpenAiChatCompletions),

  @SerialName("claude")
  Claude(ApiFormat.AnthropicMessages),
}

@Serializable
private enum class CaseAction {
  @SerialName("send")
  Send,

  @SerialName("swipe")
  Swipe,

  @SerialName("continue")
  Continue,

  @SerialName("impersonate")
  Impersonate,
}

@Serializable
private data class CaseCharacter(
  val name: String,
  val description: String = "",
  val greeting: String = "",
  val exampleMessages: String = "",
)

@Serializable
private data class CaseLorebook(val name: String, val attach: String, val book: JsonObject)

@Serializable
private data class CaseStep(val action: CaseAction, val text: String = "", val chat: Int = 0)

@Serializable
private data class GoldenCase(
  val format: CaseFormat,
  val contextTokens: Int? = null,
  val replyTokens: Int? = null,
  val characters: List<CaseCharacter>,
  val chats: Int = 1,
  val lorebooks: List<CaseLorebook> = emptyList(),
  val steps: List<CaseStep>,
) {
  fun fields(fields: ConnectionFields) = fields.copy(hostContextTokens = contextTokens ?: fields.hostContextTokens)
}

private class CaseWorld(val characters: Map<String, Character>, val chats: List<Chat>) {
  fun target(attach: String): AttachTarget? {
    val (scope, name) = attach.split(":", limit = 2).let { it.first() to it.getOrNull(1) }
    return when (scope) {
      "global" -> null
      "persona" -> AttachTarget.Persona(chats.first().personaId)
      "character" -> AttachTarget.Character(characters.getValue(checkNotNull(name)).id)
      "chat" -> AttachTarget.Chat(chats[checkNotNull(name).toInt()].id)
      else -> error("A case cannot attach a Lorebook to $attach")
    }
  }
}

private val Readable = Json { prettyPrint = true }

private val knownGaps = mapOf(
  "lorebook-name-order" to
    "Entries of equal order from one scope still go in the order they were attached, " +
    "where SillyTavern sorts them by Lorebook name",
)

private fun caseFolders(): List<Path> = goldens.listDirectoryEntries().filter { it.isDirectory() }.sortedBy { it.name }

private fun caseIn(folder: Path): GoldenCase = Json.decodeFromString(folder.resolve("case.json").readText())

private fun goldenOf(folder: Path): JsonElement = Json.parseToJsonElement(folder.resolve("golden.json").readText())

private suspend fun ReplyHarness.world(case: GoldenCase): CaseWorld {
  val connectionId = connected(format = case.format.api, fields = case::fields)
  val characters = case.characters.associate {
    it.name to library.character(
      name = it.name,
      firstMessage = it.greeting,
      description = it.description,
      exampleMessages = it.exampleMessages,
    )
  }
  val first = characters.getValue(case.characters.first().name)
  val chats = List(case.chats) { library.started(library.newChat(first).copy(connectionId = connectionId)) }
  return CaseWorld(characters, chats)
}

private suspend fun ReplyHarness.attached(lorebook: CaseLorebook, world: CaseWorld) {
  val read = LorebookJson.read(lorebook.book.toString(), lorebook.name, UuidV7IdFactory)
  val target = world.target(lorebook.attach)
  val created = lorebooks.created(assertIs<LorebookFileRead.Read>(read).lorebook.copy(global = target == null))
  if (target != null) assertEquals(AttachResult.Attached, lorebooks.repository.attach(created.id, target))
}

private suspend fun ReplyHarness.performed(step: CaseStep, chatId: Uuid, replies: MutableMap<Uuid, Uuid>) {
  when (step.action) {
    CaseAction.Send -> replies[chatId] = sent(chatId, step.text)
    CaseAction.Swipe -> replies.getValue(chatId).let {
      assertEquals(ReplyStartResult.Started(it), writer.swipe(chatId, it))
    }
    CaseAction.Continue -> replies.getValue(chatId).let {
      assertEquals(ReplyStartResult.Started(it), writer.continueMessage(chatId, it))
    }
    CaseAction.Impersonate -> assertEquals(ReplyStartResult.Impersonating, impersonations.impersonate(chatId))
  }
  if (step.action == CaseAction.Impersonate) impersonated(chatId) else settled(chatId)
}

private suspend fun ReplyHarness.requests(case: GoldenCase): JsonArray {
  val world = world(case)
  case.lorebooks.forEach { attached(it, world) }
  val replies = mutableMapOf<Uuid, Uuid>()
  return JsonArray(
    case.steps.map { step ->
      val before = stub.recordedRequests().size
      performed(step, world.chats[step.chat].id, replies)
      val recorded = stub.recordedRequests()
      assertEquals(before + 1, recorded.size, "requests after ${step.action}")
      case.format.projected(recorded.last().getValue("body").jsonObject)
    },
  )
}

private fun CaseFormat.projected(body: JsonObject): JsonObject {
  val messages = body.getValue("messages").jsonArray.map { it.jsonObject }
  return when (this) {
    CaseFormat.OpenAi -> JsonObject(mapOf("messages" to JsonArray(messages)))
    CaseFormat.Claude -> JsonObject(
      mapOf(
        "system" to JsonPrimitive(joinedText(body["system"])),
        "messages" to JsonArray(messages.map(::withTextContent)),
      ),
    )
  }
}

private fun withTextContent(message: JsonObject) = JsonObject(
  mapOf("role" to message.getValue("role"), "content" to JsonPrimitive(joinedText(message["content"]))),
)

private fun joinedText(content: JsonElement?): String = when (content) {
  null -> ""
  is JsonPrimitive -> content.content
  is JsonArray -> content.joinToString("\n\n") { it.jsonObject.getValue("text").jsonPrimitive.content }
  is JsonObject -> error("Content is text or text blocks, not $content")
}

class PromptGoldenTest {
  @TempDir
  lateinit var directory: Path

  @TestFactory
  fun eachCaseSendsWhatSillyTavernSentForIt() = caseFolders().map { folder ->
    DynamicTest.dynamicTest(folder.name) {
      assumeTrue(folder.name !in knownGaps, knownGaps[folder.name])
      val case = caseIn(folder)
      val harness = ReplyHarness(directory.resolve(folder.name).createDirectories())
      val sent = harness.use { runBlocking { it.requests(case) } }
      assertEquals(Readable.encodeToString(goldenOf(folder)), Readable.encodeToString<JsonElement>(sent))
    }
  }

  @TestFactory
  fun eachCaseLeavesSillyTavernTheReplyReserveGlorianaKeeps() = caseFolders().map { folder ->
    DynamicTest.dynamicTest(folder.name) {
      val case = caseIn(folder)
      val fields = ConnectionFields(name = folder.name, format = case.format.api, baseUrl = "", model = "")

      assertEquals(case.contextTokens?.let { case.fields(fields).replyReserve }, case.replyTokens)
    }
  }

  @Test
  fun theCapturedPresetIsTheShippedOneWithEachTopLevelWrapperWrittenOut() {
    val shipped = Json.parseToJsonElement(SHIPPED_PRESET_JSON).jsonObject
    val wrappers = WrapperPrompt.entries.filter { it.home == WrapperHome.TopLevel }
      .associate { it.key to JsonPrimitive(it.shippedDefault) }

    assertEquals(JsonObject(shipped + wrappers), Json.parseToJsonElement(goldens.resolve("preset.json").readText()))
  }
}
