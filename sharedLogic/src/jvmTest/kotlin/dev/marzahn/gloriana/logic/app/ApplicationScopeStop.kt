package dev.marzahn.gloriana.logic.app

import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private val WORK_LIMIT = 10.seconds

fun ApplicationScope.stopBeforeItsDatabaseCloses() {
  val work = coroutineContext.job
  work.cancel()
  val ended = runBlocking { withTimeoutOrNull(WORK_LIMIT) { work.join() } } != null
  check(ended) {
    "Application work still ran $WORK_LIMIT after it was cancelled; its database must stay open until it ends"
  }
}
