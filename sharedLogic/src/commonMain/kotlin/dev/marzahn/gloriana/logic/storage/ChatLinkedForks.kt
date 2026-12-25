package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

internal class ChatLinkedForks(
  private val lorebooks: ChatLorebookFork,
  private val regexSets: ChatRegexSetFork,
  private val rendering: ChatRenderingFork,
  private val snippets: ChatSnippetFork,
) {
  suspend fun inForkOfChat(sourceChatId: Uuid, newChatId: Uuid, messages: ForkedMessages, now: Long) {
    lorebooks.inForkOfChat(sourceChatId, newChatId, now)
    regexSets.inForkOfChat(sourceChatId, newChatId, now)
    rendering.inForkOfChat(sourceChatId, newChatId, messages.newIds, now)
    messages.lastPosition?.let { cutoff -> snippets.inForkOfChat(sourceChatId, newChatId, cutoff, now) }
  }
}

internal class ForkedMessages(val newIds: Map<Uuid, Uuid>, val lastPosition: Long?)
