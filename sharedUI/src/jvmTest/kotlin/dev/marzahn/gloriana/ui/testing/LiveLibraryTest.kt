package dev.marzahn.gloriana.ui.testing

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.nameField
import dev.marzahn.gloriana.ui.characters.openPersona
import dev.marzahn.gloriana.ui.characters.type
import dev.marzahn.gloriana.ui.personas.PersonaViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import org.koin.compose.viewmodel.koinViewModel
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class LiveLibraryTest {
  @Test
  fun thePersonaPagesViewModelStopsQueryingBeforeItsDatabaseCloses() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      openPersona(library, "Wren")
    }
    type(nameField("Wren"), "Wren 2")
    waitForIdle()
    onNode(nameField("Wren 2")).assertExists()
  }

  @Test
  fun liveLibraryClearsItsViewModelsBeforeItsDatabaseCloses() = runComposeUiTest {
    val scope = CompletableDeferred<CoroutineScope>()
    LiveLibrary.use { library ->
      setContent {
        library.Show {
          val viewModel: PersonaViewModel = koinViewModel()
          SideEffect { scope.complete(viewModel.viewModelScope) }
        }
      }
      waitForIdle()
      assertTrue(scope.await().isActive)
    }
    assertFalse(scope.await().isActive)
  }
}
