package dev.marzahn.gloriana.ui.testing

import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private val WORK_LIMIT = 10.seconds

fun Job.stopBeforeItsDatabaseCloses() {
  cancel()
  val ended = runBlocking { withTimeoutOrNull(WORK_LIMIT) { join() } } != null
  check(ended) { "Work still ran $WORK_LIMIT after it was cancelled; its database must stay open until it ends" }
}
