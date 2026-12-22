package dev.marzahn.gloriana.logic.app

import kotlin.concurrent.Volatile

private const val ENTRY = "A failure was replaced by a fallback"

@RequiresOptIn("Only the app graph and test recorders choose the log that fallbacks are written to")
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION)
annotation class ChoosesFallbackLog

object FallbackLog {
  @Volatile
  private var log: ProblemLog = platformProblemLog

  fun record(cause: Throwable) = log.record(ENTRY, cause.withoutMessages())

  @ChoosesFallbackLog
  fun replaceLog(replacement: ProblemLog): ProblemLog {
    val replaced = log
    log = replacement
    return replaced
  }
}

@OptIn(ChoosesFallbackLog::class)
internal class GraphFallbackLog(graphLog: ProblemLog) : AutoCloseable {
  init {
    FallbackLog.replaceLog(graphLog)
  }

  override fun close() {
    FallbackLog.replaceLog(platformProblemLog)
  }
}

internal expect fun Throwable.withoutMessages(): Throwable
