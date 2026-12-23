package dev.marzahn.gloriana.ui.testing

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.contextlog.ContextLogDatabase
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import dev.marzahn.gloriana.ui.characters.nameField
import dev.marzahn.gloriana.ui.characters.openPersona
import dev.marzahn.gloriana.ui.characters.type
import dev.marzahn.gloriana.ui.personas.PersonaViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.Koin
import org.koin.dsl.module
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

private class EmptyViewModel : ViewModel()

private class ClearingFailed : Exception()

private class UnclearableViewModel : ViewModel() {
  override fun onCleared() = throw ClearingFailed()
}

private class LeftBehind(koin: Koin) {
  val scope: ApplicationScope = koin.get()
  private val database: GlorianaDatabase = koin.get()
  private val contextLog: ContextLogDatabase = koin.get()
  private val directory: Path = koin.get<LibraryDirectory>().path()

  @OptIn(ExperimentalPathApi::class)
  fun release() {
    scope.stopBeforeItsDatabaseCloses()
    database.close()
    contextLog.close()
    directory.deleteRecursively()
  }
}

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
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
      library.koin.get<ApplicationScope>().launch(UnconfinedTestDispatcher()) {
        try {
          awaitCancellation()
        } finally {
          workHadEnded = work.isCompleted
        }
      }
    }
    assertTrue(workHadEnded)
  }

  @Test
  fun aLibraryThatFailsToCloseSharesNoApplicationScopeWithTheNextOne() {
    lateinit var leftBehind: LeftBehind
    assertFailsWith<ClearingFailed> {
      LiveLibrary.use(extraModule = module { factory { UnclearableViewModel() } }) { library ->
        leftBehind = LeftBehind(library.koin)
        library.viewModel<UnclearableViewModel>()
      }
    }
    leftBehind.release()

    LiveLibrary.use { next -> assertNotSame(leftBehind.scope, next.koin.get<ApplicationScope>()) }
  }
}
