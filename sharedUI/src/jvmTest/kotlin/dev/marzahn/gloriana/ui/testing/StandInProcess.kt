package dev.marzahn.gloriana.ui.testing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedState
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import dev.marzahn.gloriana.ui.state.SavedStateRegistryHost

private class StandInActivity(
  restored: SavedState?,
  override val viewModelStore: ViewModelStore = ViewModelStore(),
  private val host: SavedStateRegistryHost = SavedStateRegistryHost(restored),
) : SavedStateRegistryOwner by host, ViewModelStoreOwner {

  init {
    enableSavedStateHandles()
    host.lifecycle.currentState = Lifecycle.State.RESUMED
  }

  fun saved(): SavedState = host.saved()
}

@OptIn(ExperimentalTestApi::class)
class StandInProcess(private val test: ComposeUiTest, private val onRestart: () -> Unit = {}) {
  private var activity by mutableStateOf(test.runOnUiThread { StandInActivity(restored = null) })
  private var saveables by mutableStateOf(SaveableStateRegistry(null) { true })
  private var alive by mutableStateOf(true)

  @Composable
  fun Running(content: @Composable () -> Unit) {
    if (!alive) return
    CompositionLocalProvider(
      LocalSaveableStateRegistry provides saveables,
      LocalSavedStateRegistryOwner provides activity,
      LocalViewModelStoreOwner provides activity,
      content = content,
    )
  }

  fun killAndReopen() = restart {
    test.runOnUiThread { activity.viewModelStore.clear() }
    onRestart()
    ViewModelStore()
  }

  fun recreateActivity() = restart { activity.viewModelStore }

  private fun restart(nextStore: () -> ViewModelStore) {
    val savedActivity = test.runOnUiThread { activity.saved() }
    val savedSaveables = test.runOnUiThread { saveables.performSave() }
    alive = false
    test.waitForIdle()
    val store = nextStore()
    activity = test.runOnUiThread { StandInActivity(savedActivity, store) }
    saveables = SaveableStateRegistry(savedSaveables) { true }
    alive = true
    test.waitForIdle()
  }
}
