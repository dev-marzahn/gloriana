package dev.marzahn.gloriana.logic.app

import org.koin.dsl.module
import org.koin.dsl.onClose

fun interface ProblemLog {
  fun record(message: String, cause: Throwable)
}

expect val platformProblemLog: ProblemLog

val problemLogModule = module {
  single { platformProblemLog }
  single(createdAtStart = true) { GraphFallbackLog(get()) } onClose { it?.close() }
}
