package dev.marzahn.gloriana.ui.testing

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.nameField
import dev.marzahn.gloriana.ui.characters.openPersona
import dev.marzahn.gloriana.ui.characters.type
import dev.marzahn.gloriana.ui.personas.PersonaViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.compose.viewmodel.koinViewModel
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class EmptyViewModel : ViewModel()

@OptIn(ExperimentalTestApi::class)
class LiveLibraryTest {
  @Test
  @HeavyUi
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
  @HeavyUi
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

  @Test
  fun theWorkOfAViewModelTakenFromTheLibraryEndsBeforeTheApplicationScopeStops() = runBlocking {
    val thisThreadsEventLoop = coroutineContext.minusKey(Job)
    var workHadEnded = false
    LiveLibrary.use(extraModule = module { factory { EmptyViewModel() } }) { library ->
      val work = library.viewModel<EmptyViewModel>().viewModelScope
        .launch(thisThreadsEventLoop, CoroutineStart.UNDISPATCHED) { awaitCancellation() }
      library.koin.get<ApplicationScope>().launch(Dispatchers.Unconfined) {
        try {
          awaitCancellation()
        } finally {
          workHadEnded = work.isCompleted
        }
      }
    }
    assertTrue(workHadEnded)
  }
}
