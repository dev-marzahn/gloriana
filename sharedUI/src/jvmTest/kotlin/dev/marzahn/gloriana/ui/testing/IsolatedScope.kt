package dev.marzahn.gloriana.ui.testing

import dev.marzahn.gloriana.logic.app.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

private const val SCOPE_JOIN_WAIT_MILLIS = 10_000L

suspend fun ApplicationScope.joinChildren() {
  val job = coroutineContext[Job]
  withTimeout(SCOPE_JOIN_WAIT_MILLIS) {
    job?.children?.toList()?.joinAll()
  }
}

fun <T> withIsolatedScope(block: suspend CoroutineScope.(ApplicationScope) -> T): T {
  val scope = ApplicationScope(onFailure = { throw it })
  return try {
    runBlocking { block(scope) }
  } finally {
    scope.cancel()
  }
}
