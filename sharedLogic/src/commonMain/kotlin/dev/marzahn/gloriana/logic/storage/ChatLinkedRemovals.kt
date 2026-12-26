package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

internal class ChatLinkedRemovals(
  private val lorebooks: LorebookLinkRemoval,
  private val regexSets: ChatRegexSetRemoval,
  private val variables: ChatVariableRemoval,
  private val snippets: ChatSnippetRemoval,
  private val rendering: RenderingStateRemoval,
) {
  suspend fun inDeleteOfChat(chatId: Uuid) {
    lorebooks.inDeleteOfChat(chatId)
    regexSets.inDeleteOfChat(chatId)
    variables.inDeleteOfChat(chatId)
    snippets.inDeleteOfChat(chatId)
    rendering.inDeleteOfChat(chatId)
  }
}
