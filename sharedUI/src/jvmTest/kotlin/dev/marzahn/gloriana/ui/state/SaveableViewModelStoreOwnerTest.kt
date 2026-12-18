package dev.marzahn.gloriana.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.StandInProcess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val KEY = "kept"

private class Holder(val saved: SavedStateHandle) : ViewModel()

@OptIn(ExperimentalTestApi::class)
class SaveableViewModelStoreOwnerTest {
  private fun keptAcrossProcessDeath(owner: @Composable () -> ViewModelStoreOwner): String? {
    var restored: String? = null
    runComposeUiTest {
      val process = StandInProcess(this)
      var holder: Holder? = null
      setContent {
        process.Running {
          CompositionLocalProvider(LocalViewModelStoreOwner provides owner()) {
            holder = viewModel { Holder(createSavedStateHandle()) }
          }
        }
      }
      waitForIdle()
      checkNotNull(holder).saved[KEY] = "yes"
      holder = null

      process.killAndReopen()

      restored = checkNotNull(holder).saved[KEY]
    }
    return restored
  }

  @Test
  fun aChildViewModelStoreOnTheActivityRegistryLosesItsHandles() {
    assertNull(keptAcrossProcessDeath { rememberViewModelStoreOwner() })
  }

  @Test
  fun aSaveableViewModelStoreKeepsItsHandles() {
    assertEquals("yes", keptAcrossProcessDeath { rememberSaveableViewModelStoreOwner() })
  }

  @HeavyUi
  @Test
  fun theRegistryHostIsDestroyedWhenItLeavesTheComposition() = runComposeUiTest {
    var shown by mutableStateOf(true)
    var host: SavedStateRegistryHost? = null
    setContent { if (shown) host = rememberSavedStateRegistryHost() }
    waitForIdle()
    assertEquals(Lifecycle.State.CREATED, checkNotNull(host).lifecycle.currentState)

    shown = false
    waitForIdle()

    assertEquals(Lifecycle.State.DESTROYED, checkNotNull(host).lifecycle.currentState)
  }
}
