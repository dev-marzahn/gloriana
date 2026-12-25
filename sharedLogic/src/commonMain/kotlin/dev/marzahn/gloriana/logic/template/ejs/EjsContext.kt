package dev.marzahn.gloriana.logic.template.ejs

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

class EjsContext(
  val character: CharacterFields,
  val persona: PersonaInPrompt,
  val chatId: Uuid,
  val messages: List<ChatMessage>,
  val lorebooks: List<AppliedLorebook>,
  val moment: MacroMoment,
)

internal fun EjsContext.asJson(): String = Json.encodeToString(
  ChatJson(
    clock = ClockJson(moment.clock.epochMillis, moment.clock.utcOffsetSeconds),
    seed = moment.seed.toInt(),
    context = ContextJson(
      char = character.name,
      user = persona.name,
      chatId = chatId.toString(),
      lastUserMessage = lastShown(MessageRole.User),
      lastCharMessage = lastShown(MessageRole.Character),
    ),
    character = character.asJson(),
    messages = messages.map { MessageJson(it.ejsRole, it.shown.text) },
    lorebooks = lorebooks.map { applied ->
      val entries = applied.lorebook.entries.map { EntryJson(it.fields.comment, it.fields.content) }
      LorebookJson(applied.lorebook.name, entries)
    },
  ),
)

private fun EjsContext.lastShown(role: MessageRole): String =
  messages.lastOrNull { !it.hidden && it.role == role }?.shown?.text.orEmpty()

private val ChatMessage.ejsRole: String
  get() = when {
    hidden -> "system"
    role == MessageRole.User -> "user"
    else -> "assistant"
  }

private fun CharacterFields.asJson() = CharacterJson(
  name = name,
  description = description,
  personality = personality,
  scenario = scenario,
  firstMessage = firstMessage,
  messageExample = exampleMessages,
  creatorNotes = creatorNotes,
  systemPrompt = systemPrompt,
  postHistoryInstructions = postHistoryInstructions,
  alternateGreetings = alternateGreetings,
  depthPrompt = characterNote?.text.orEmpty(),
  creator = creator,
)

@Serializable
private class ChatJson(
  val clock: ClockJson,
  val seed: Int,
  val context: ContextJson,
  val character: CharacterJson,
  val messages: List<MessageJson>,
  val lorebooks: List<LorebookJson>,
)

@Serializable
private class ClockJson(val epochMillis: Long, val utcOffsetSeconds: Int)

@Serializable
private class ContextJson(
  val char: String,
  val user: String,
  @SerialName("chat_id") val chatId: String,
  val lastUserMessage: String,
  val lastCharMessage: String,
)

@Serializable
private data class CharacterJson(
  val name: String,
  val description: String,
  val personality: String,
  val scenario: String,
  @SerialName("first_message") val firstMessage: String,
  @SerialName("message_example") val messageExample: String,
  @SerialName("creator_notes") val creatorNotes: String,
  @SerialName("system_prompt") val systemPrompt: String,
  @SerialName("post_history_instructions") val postHistoryInstructions: String,
  @SerialName("alternate_greetings") val alternateGreetings: List<String>,
  @SerialName("depth_prompt") val depthPrompt: String,
  val creator: String,
)

@Serializable
private class MessageJson(val role: String, val text: String)

@Serializable
private class LorebookJson(val name: String, val entries: List<EntryJson>)

@Serializable
private class EntryJson(val title: String, val content: String)
