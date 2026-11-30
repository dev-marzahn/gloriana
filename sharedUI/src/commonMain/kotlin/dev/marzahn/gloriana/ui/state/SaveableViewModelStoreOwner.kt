package dev.marzahn.gloriana.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.savedstate.SavedState
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.savedState

@Composable
fun rememberSaveableViewModelStoreOwner(): ViewModelStoreOwner =
  rememberViewModelStoreOwner(savedStateRegistryOwner = rememberSavedStateRegistryHost())

@Composable
fun rememberSavedStateRegistryHost(): SavedStateRegistryHost {
  val host = rememberSaveable(saver = SavedStateRegistryHost.Saver) { SavedStateRegistryHost(restored = null) }
  DisposableEffect(host) { onDispose { host.lifecycle.currentState = Lifecycle.State.DESTROYED } }
  return host
}

class SavedStateRegistryHost(restored: SavedState?) : SavedStateRegistryOwner {
  private val controller = SavedStateRegistryController.create(this)

  override val lifecycle = LifecycleRegistry(this)

  override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

  init {
    controller.performAttach()
    controller.performRestore(restored)
    lifecycle.currentState = Lifecycle.State.CREATED
  }

  fun saved(): SavedState = savedState().also(controller::performSave)

  companion object {
    val Saver = Saver<SavedStateRegistryHost, SavedState>(save = { it.saved() }, restore = ::SavedStateRegistryHost)
  }
}
