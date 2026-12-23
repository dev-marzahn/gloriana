package dev.marzahn.gloriana.ui.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlin.uuid.Uuid

class TestViewModels : ViewModelStoreOwner {
  override val viewModelStore = ViewModelStore()

  private val clearedWork = mutableListOf<Job>()

  fun <V : ViewModel> keep(viewModel: V): V {
    viewModelStore.put(Uuid.random().toString(), viewModel)
    return viewModel
  }

  fun clear() {
    clearedWork += viewModelStore.keys().mapNotNull { viewModelStore[it]?.viewModelScope?.coroutineContext?.job }
    viewModelStore.clear()
  }

  fun stop() {
    clear()
    clearedWork.forEach { it.stopBeforeItsDatabaseCloses() }
    clearedWork.clear()
  }
}
