package dev.marzahn.gloriana.ui.testing

import dev.marzahn.gloriana.logic.keys.OsKeychain
import dev.marzahn.gloriana.logic.testing.HANG_LIMIT
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.Executors
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
fun withMainOnItsOwnThread(test: suspend CoroutineScope.() -> Unit) =
  Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { mainThread ->
    Dispatchers.setMain(mainThread)
    try {
      runBlocking { test() }
    } finally {
      Dispatchers.resetMain()
    }
  }

fun inLibraryWithMainOnItsOwnThread(
  keychain: OsKeychain = MemoryKeychain(),
  test: suspend CoroutineScope.(LiveLibrary) -> Unit,
) = withMainOnItsOwnThread {
  LiveLibrary.use(keychain) { library ->
    test(library)
    coroutineContext.cancelChildren()
  }
}

suspend fun <T> beforeTheNextState(act: () -> T): T = withContext(Dispatchers.Main) { act() }

suspend fun asksToLeaveRightAfter(losesEdits: () -> Boolean, edit: () -> Unit) {
  assertFalse(beforeTheNextState(losesEdits))
  assertTrue(
    beforeTheNextState {
      edit()
      losesEdits()
    },
  )
}

fun CoroutineScope.keepShowing(state: StateFlow<*>) = launch(Dispatchers.Main) { state.collect {} }

suspend inline fun <reified S : Any> StateFlow<*>.whenIt(crossinline holds: (S) -> Boolean = { true }): S =
  assertIs<S>(withTimeout(HANG_LIMIT) { first { it is S && holds(it) } })
