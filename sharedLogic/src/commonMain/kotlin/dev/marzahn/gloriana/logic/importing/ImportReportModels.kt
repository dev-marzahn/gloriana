package dev.marzahn.gloriana.logic.importing

import dev.marzahn.gloriana.logic.tasks.TaskProgress
import kotlin.uuid.Uuid

data class ImportedItem<Kind, Detail>(
  val name: String,
  val kind: Kind,
  val id: Uuid,
  val detail: Detail,
)

data class SkippedItem<Kind, Reason>(
  val name: String,
  val kind: Kind,
  val reason: Reason,
  val count: Int = 1,
)

data class FailedItem<Kind, Reason>(
  val name: String,
  val kind: Kind,
  val reason: Reason,
)

data class KindProgress<out Kind>(
  val kind: Kind,
  val done: Int,
  val total: Int,
  val active: Boolean,
)

class ImportProgress<Kind, Report>(
  val progress: TaskProgress,
  val reading: Boolean,
  val kinds: List<KindProgress<Kind>>,
  private val buildCutReport: () -> Report,
  private val buildFailureReport: (() -> Report)? = null,
) {
  fun cutReport(): Report = buildCutReport()

  fun failureReport(): Report? = buildFailureReport?.invoke()
}

sealed interface ImportOutcome<out Report, out Problem> {
  sealed interface WithReport<out Report> : ImportOutcome<Report, Nothing> {
    val report: Report
  }

  data class Completed<out Report>(override val report: Report) : WithReport<Report>

  data class Cut<out Report>(override val report: Report) : WithReport<Report>

  data class Failed<out Report, out Problem>(
    val problem: Problem,
    val partialReport: Report? = null,
  ) : ImportOutcome<Report, Problem>
}

fun <Report, Problem> ImportOutcome<Report, Problem>.reportOrNull(): Report? = when (this) {
  is ImportOutcome.WithReport -> report
  is ImportOutcome.Failed -> null
}
