package dev.marzahn.gloriana.ui.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertTrue

private class WorkingViewModel(eventLoop: CoroutineContext) : ViewModel() {
  val work = viewModelScope.launch(eventLoop, CoroutineStart.UNDISPATCHED) { awaitCancellation() }
}

private const val PAGE = "page"

class TestViewModelsTest {
  @Test
  fun stoppingWaitsForViewModelsAlreadyClearedAndForOnesAPageOnScreenHolds() = runBlocking {
    val thisThreadsEventLoop = coroutineContext.minusKey(Job)
    val app = koinApplication { modules(module { factory { WorkingViewModel(thisThreadsEventLoop) } }) }
    val viewModels = TestViewModels().apply { followAllBuiltBy(app.koin) }
    val cleared = viewModels.keep(WorkingViewModel(thisThreadsEventLoop))
    viewModels.clear()
    val onScreen: WorkingViewModel = app.koin.get()
    val pages = ViewModelStoreProvider(viewModels.viewModelStore, parentKey = "pages")
    pages.getOrCreate(PAGE).put("screen", onScreen)

    pages.acquireToken(PAGE).use { viewModels.stop() }

    assertTrue(cleared.work.isCompleted, "work of the ViewModel cleared earlier")
    assertTrue(onScreen.work.isCompleted, "work of the ViewModel on screen")
  }
}
