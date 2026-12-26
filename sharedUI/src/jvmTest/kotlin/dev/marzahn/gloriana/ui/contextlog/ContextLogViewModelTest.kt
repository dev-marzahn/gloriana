package dev.marzahn.gloriana.ui.contextlog

import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.ui.testing.TestViewModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class ContextLogViewModelTest {
  private val chatId = Uuid.random()
  private val stored = mutableMapOf<Uuid, MutableStateFlow<ContextLog?>>()
  private val viewModels = TestViewModels()
  private val model by lazy {
    viewModels.keep(ContextLogViewModel({ id -> stored.getValue(id) }, { flowOf(LogFailureWords.AfterRestart()) }))
  }

  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() {
    viewModels.stop()
    Dispatchers.resetMain()
  }

  private fun kept(log: ContextLog? = contextLog()): ContextLogRoute {
    val id = Uuid.random()
    stored[id] = MutableStateFlow(log)
    return ContextLogRoute(chatId, id, LogOpenedFrom.ContextLogs)
  }

  private fun watching(check: suspend () -> Unit) = runBlocking {
    val collecting = launch(Dispatchers.Main) { model.state.collect {} }
    check()
    collecting.cancel()
  }

  private suspend inline fun <reified S : ContextLogPageState> page(): S =
    withTimeout(WAIT_MILLIS) { model.state.first { it is S } as S }

  @Test
  fun aLogRemovedWhileOpenStaysOnThePage() = watching {
    val route = kept()
    model.show(route)
    val shown = page<ContextLogPageState.Shown>()

    stored.getValue(route.logId).value = null

    assertEquals(shown.page, assertIs<ContextLogPageState.Shown>(model.state.value).page)
  }

  @Test
  fun aLogRemovedBeforeItOpenedIsGone() = watching {
    model.show(kept(log = null))

    page<ContextLogPageState.Gone>()
  }

  @Test
  fun anotherLogOpensUnfolded() = watching {
    model.show(kept())
    page<ContextLogPageState.Shown>()
    model.on(ContextLogIntent.Fold(0))
    assertEquals(setOf(0), page<ContextLogPageState.Shown>().folded)

    model.show(kept())

    assertEquals(emptySet(), page<ContextLogPageState.Shown>().folded)
  }

  @Test
  fun foldAllFoldsEveryRowThenUnfoldsThem() = watching {
    model.show(kept())
    val rows = page<ContextLogPageState.Shown>().page.rows.indices.toSet()

    model.on(ContextLogIntent.FoldAll)
    assertEquals(rows, page<ContextLogPageState.Shown>().folded)

    model.on(ContextLogIntent.FoldAll)
    assertEquals(emptySet(), page<ContextLogPageState.Shown>().folded)
  }
}
