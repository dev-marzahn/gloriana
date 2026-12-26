package dev.marzahn.gloriana.logic.testing

import dev.marzahn.gloriana.logic.app.ChoosesFallbackLog
import dev.marzahn.gloriana.logic.app.FallbackLog
import dev.marzahn.gloriana.logic.app.ProblemLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

@OptIn(ChoosesFallbackLog::class)
class RecordedFallbacks: AutoCloseable {
  private val recorded = MutableStateFlow<List<String>>(emptyList())

  private val replacedLog = FallbackLog.replaceLog(
    ProblemLog { message, cause -> recorded.update { it + "$message\n${cause.stackTraceToString()}" } },
  )

  val entries: List<String> get() = recorded.value

  suspend fun awaitFirst(): String = recorded.first { it.isNotEmpty() }.first()

  override fun close() {
    FallbackLog.replaceLog(replacedLog)
  }
}
