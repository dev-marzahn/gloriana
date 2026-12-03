package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.connection.api.ExampleSide
import dev.marzahn.gloriana.logic.connection.api.ExampleSpeaker

private val exampleStart = Regex("<START>", RegexOption.IGNORE_CASE)

internal class ExampleTurn(val speaker: ExampleSpeaker, val text: String)

internal class ExampleSpeakers(userName: String, characterName: String) {
  private val userThenCharacter = listOf(
    ExampleSpeaker(ExampleSide.User, userName),
    ExampleSpeaker(ExampleSide.Character, characterName),
  )

  fun dialogue(block: String): List<ExampleTurn> {
    val turns = mutableListOf<ExampleTurn>()
    var speaking: ExampleSpeaker? = null
    val lines = mutableListOf<String>()
    block.replace("\r", "").lines().forEach { line ->
      val speaker = userThenCharacter.firstOrNull { line.startsWith("${it.name}:") }
      if (speaker != null && speaker != speaking) {
        speaking?.let {
          turns += turn(it, lines)
          lines.clear()
        }
        speaking = speaker
      }
      lines += line
    }
    speaking?.let { turns += turn(it, lines) }
    return turns
  }

  private fun turn(speaker: ExampleSpeaker, lines: List<String>) =
    ExampleTurn(speaker, lines.joinToString("\n").replaceFirst("${speaker.name}:", "").trim())
}

internal fun exampleBlocks(examples: String): List<String> =
  examples.split(exampleStart).filter(String::isNotBlank).map(String::trim)
