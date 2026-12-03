package dev.marzahn.gloriana.logic.testing

import dev.marzahn.gloriana.logic.app.ApplicationScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private val WORK_LIMIT = 10.seconds

fun ApplicationScope.stopBeforeItsDatabaseCloses() = coroutineContext.job.stopBeforeItsDatabaseCloses()

fun Job.stopBeforeItsDatabaseCloses() {
  cancel()
  val ended = runBlocking { withTimeoutOrNull(WORK_LIMIT) { join() } } != null
  check(ended) { "Work still ran $WORK_LIMIT after it was cancelled; its database must stay open until it ends" }
}
