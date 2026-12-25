package dev.marzahn.gloriana.ui.chats

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class PendingAnswer(private val scope: CoroutineScope) {
  private var afterAnswer: (() -> Unit)? = null
  private var asking: Job? = null

  fun ask(then: () -> Unit, question: suspend () -> Unit) {
    forget()
    afterAnswer = then
    asking = scope.launch { question() }
  }

  fun take(): (() -> Unit)? = afterAnswer.also { forget() }

  fun forget() {
    asking?.cancel()
    asking = null
    afterAnswer = null
  }
}
