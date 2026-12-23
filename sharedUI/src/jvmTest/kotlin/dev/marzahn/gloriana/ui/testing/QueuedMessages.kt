package dev.marzahn.gloriana.ui.testing

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList

suspend fun AppMessages.textsQueuedOnceDone(work: ApplicationScope): List<String> {
  work.joinChildren()
  val end = AppMessage("the end of the queue")
  show(end)
  return messages.takeWhile { it !== end }.toList().map { it.text }
}
