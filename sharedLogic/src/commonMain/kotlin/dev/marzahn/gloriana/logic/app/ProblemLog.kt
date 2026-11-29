package dev.marzahn.gloriana.logic.app

import org.koin.dsl.module

fun interface ProblemLog {
  fun record(message: String, cause: Throwable)
}

expect val platformProblemLog: ProblemLog

val problemLogModule = module {
  single { platformProblemLog }
}
