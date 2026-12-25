package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class ChatPageActionsTest {
  @Test
  fun `a retry or a message action stops the return to the reading place, a section or scripts don't`() {
    val stopping = listOf(ChatIntent.Retry, MessageIntent.StartEdit(Uuid.random()))
    val keeping = listOf(ChatIntent.SetBlockOpen(BlockKind.Html("Status"), open = true), ChatIntent.RunChatScripts {})
    val steps = mutableListOf<Any>()
    val actions = ChatPageActions(on = steps::add, open = {}).beforeEveryMessageChange { steps += "stop" }

    (stopping + keeping).forEach(actions.on)

    assertEquals(stopping.flatMap { listOf("stop", it) } + keeping, steps)
  }

  @Test
  fun `a send with a picked Connection jumps to the latest message first, dismissing a note doesn't`() {
    val send = ChatIntent.SendWith(Uuid.random())
    val steps = mutableListOf<Any>()
    val actions = ChatPageActions(on = steps::add, open = {}).beforeSendingWithAConnection { steps += "jump" }

    listOf(send, ChatIntent.DismissNote).forEach(actions.on)

    assertEquals(listOf("jump", send, ChatIntent.DismissNote), steps)
  }
}
