package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.chat.ImportedSwipe
import dev.marzahn.gloriana.logic.json.arrayAt
import dev.marzahn.gloriana.logic.json.asBoolean
import dev.marzahn.gloriana.logic.json.asString
import dev.marzahn.gloriana.logic.json.int
import dev.marzahn.gloriana.logic.json.objectAt
import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.json.string
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

internal data class ParsedSillyTavernMessage(
  val isUser: Boolean,
  val hidden: Boolean,
  val swipes: List<ImportedSwipe>,
  val shownSwipe: Int,
)

internal data class ParsedSillyTavernChat(
  val userName: String?,
  val characterName: String?,
  val messages: List<ParsedSillyTavernMessage>,
)

internal sealed interface SillyTavernChatRead {
  data class Parsed(val chat: ParsedSillyTavernChat) : SillyTavernChatRead

  data object GroupChat : SillyTavernChatRead

  data object Damaged : SillyTavernChatRead
}

internal object SillyTavernChatReader {
  fun read(text: String): SillyTavernChatRead {
    val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val header = lines.firstOrNull()?.let { parsedElement(it) as? JsonObject }
      ?: return SillyTavernChatRead.Damaged
    return when {
      header["is_group"].asBoolean() == true -> SillyTavernChatRead.GroupChat
      else -> parseBody(header, lines.drop(1))
    }
  }

  private fun parseBody(header: JsonObject, messageLines: List<String>): SillyTavernChatRead {
    val messages = parseMessages(messageLines) ?: return SillyTavernChatRead.Damaged
    return SillyTavernChatRead.Parsed(
      ParsedSillyTavernChat(
        userName = header.string("user_name")?.trim()?.ifEmpty { null },
        characterName = header.string("character_name")?.trim()?.ifEmpty { null },
        messages = messages,
      ),
    )
  }

  private fun parseMessages(lines: List<String>): List<ParsedSillyTavernMessage>? = buildList {
    for (line in lines) {
      val obj = parsedElement(line) as? JsonObject ?: return null
      add(parseMessage(obj) ?: return null)
    }
  }

  private fun parseMessage(obj: JsonObject): ParsedSillyTavernMessage? {
    val mes = obj.string("mes") ?: return null
    val isUser = obj["is_user"].asBoolean() ?: false
    val hidden = obj["is_system"].asBoolean() ?: false
    val defaultReasoning = obj.objectAt("extra")?.string("reasoning").orEmpty()
    val rawSwipes = if (isUser) emptyList() else (obj["swipes"] as? JsonArray)?.mapNotNull { it.asString() }.orEmpty()
    return if (rawSwipes.isEmpty()) {
      ParsedSillyTavernMessage(isUser, hidden, listOf(ImportedSwipe(mes, defaultReasoning)), shownSwipe = 0)
    } else {
      val swipeInfos = obj.arrayAt("swipe_info")
      val shownSwipe = (obj.int("swipe_id") ?: 0).coerceIn(0, rawSwipes.lastIndex)
      val swipes = rawSwipes.mapIndexed { index, swipeText ->
        val infoReasoning = (swipeInfos.getOrNull(index) as? JsonObject)?.objectAt("extra")?.string("reasoning")
        val reasoning = infoReasoning ?: if (index == shownSwipe) defaultReasoning else ""
        ImportedSwipe(text = swipeText, reasoning = reasoning)
      }
      ParsedSillyTavernMessage(isUser = false, hidden = hidden, swipes = swipes, shownSwipe = shownSwipe)
    }
  }
}
