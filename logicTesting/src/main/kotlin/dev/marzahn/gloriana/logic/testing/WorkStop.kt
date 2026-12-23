package dev.marzahn.gloriana.logic.testing

import dev.marzahn.gloriana.logic.app.ApplicationScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes

val HANG_LIMIT = 5.minutes

fun ApplicationScope.stopBeforeItsDatabaseCloses() = coroutineContext.job.stopBeforeItsDatabaseCloses()

fun Job.stopBeforeItsDatabaseCloses() {
  cancel()
  val ended = runBlocking { withTimeoutOrNull(HANG_LIMIT) { join() } } != null
  check(ended) { "Work still ran $HANG_LIMIT after it was cancelled; its database must stay open until it ends" }
}
