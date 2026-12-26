package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.characters.Character

enum class GreetingCase {
  PickOne,
  FirstOnly,
  NoGreeting,
}

fun greetingCaseOf(greetings: List<String>): GreetingCase = when {
  greetings.size > 1 -> GreetingCase.PickOne
  greetings.any { it.isNotBlank() } -> GreetingCase.FirstOnly
  else -> GreetingCase.NoGreeting
}

fun Character.chatGreetings(): List<String> = listOf(fields.firstMessage) + fields.alternateGreetings
