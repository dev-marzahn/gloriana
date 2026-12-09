package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import kotlin.uuid.Uuid

class ChatRegexScripts(
  private val repository: RegexSetRepository,
) {
  suspend fun forChat(chatId: Uuid): List<RegexScript> =
    repository.forChat(chatId)
      .flatMap(RegexSet::scripts)
      .filter(RegexScript::runsInChat)

  suspend fun forSummarisation(chatId: Uuid): List<RegexScript> =
    repository.forChat(chatId)
      .flatMap(RegexSet::scripts)
      .filter(RegexScript::runsOnSummarisation)
}
