package dev.marzahn.gloriana.ui.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertTrue

private class WorkingViewModel(eventLoop: CoroutineContext) : ViewModel() {
  val work = viewModelScope.launch(eventLoop, CoroutineStart.UNDISPATCHED) { awaitCancellation() }
}

class TestViewModelsTest {
  @Test
  fun stoppingWaitsForViewModelsAlreadyClearedAndForOnesAScreenPutInTheStore() = runBlocking {
    val thisThreadsEventLoop = coroutineContext.minusKey(Job)
    val viewModels = TestViewModels()
    val cleared = viewModels.keep(WorkingViewModel(thisThreadsEventLoop))
    viewModels.clear()
    val onScreen = WorkingViewModel(thisThreadsEventLoop)
    viewModels.viewModelStore.put("screen", onScreen)

    viewModels.stop()

    assertTrue(cleared.work.isCompleted, "work of the ViewModel cleared earlier")
    assertTrue(onScreen.work.isCompleted, "work of the ViewModel on screen")
  }
}
