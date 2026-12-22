package dev.marzahn.gloriana.logic.app

import org.koin.dsl.module
import org.koin.dsl.onClose

class ProblemLog(private val write: (message: String, cause: MessagelessFailure) -> Unit) {
  fun record(message: String, cause: Throwable) = write(message, cause.withoutMessages())
}

expect val platformProblemLog: ProblemLog

val problemLogModule = module {
  single { platformProblemLog }
  single(createdAtStart = true) { GraphFallbackLog(get()) } onClose { it?.close() }
}
