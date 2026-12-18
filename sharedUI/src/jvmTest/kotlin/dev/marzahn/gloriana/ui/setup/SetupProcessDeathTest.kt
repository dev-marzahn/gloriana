package dev.marzahn.gloriana.ui.setup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.setup_continue
import dev.marzahn.gloriana.ui.resources.setup_next
import dev.marzahn.gloriana.ui.resources.setup_progress
import dev.marzahn.gloriana.ui.resources.setup_step_first_chat
import dev.marzahn.gloriana.ui.resources.setup_step_you
import dev.marzahn.gloriana.ui.resources.setup_you_title
import dev.marzahn.gloriana.ui.state.rememberSaveableViewModelStoreOwner
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.StandInProcess
import dev.marzahn.gloriana.ui.testing.awaitText
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.text
import kotlinx.coroutines.runBlocking
import org.koin.compose.viewmodel.koinViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SetupProcessDeathTest {
  private fun ComposeUiTest.awaitShown(setup: () -> SetupViewModel?, until: (SetupState.Shown) -> Boolean) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { (setup()?.state?.value as? SetupState.Shown)?.let(until) == true }
  }

  private fun LiveLibrary.withAConnectionAndCharacters(vararg names: String): List<Uuid> {
    created("Work")
    return runBlocking { names.map { importedCharacter(it) } }
  }

  private fun progress(number: Int, step: String) = text(Res.string.setup_progress, number, 5, step)

  @Test
  fun theAppReopensTheSetupOnItsStepWithTheTypedNameAndPickAfterProcessDeath() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      library.withAConnectionAndCharacters("Ada", "Bea")
      val process = StandInProcess(this, onRestart = library::restart)
      setContent { process.Running { library.Show { App() } } }
      awaitText(text(Res.string.setup_continue))
      onNodeWithText(text(Res.string.setup_continue)).performClick()
      awaitText(text(Res.string.setup_you_title))
      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Robin")
      awaitText("Robin")

      process.killAndReopen()

      awaitText(progress(4, text(Res.string.setup_step_you)))
      awaitText("Robin")

      onNodeWithText(text(Res.string.setup_next)).performClick()
      awaitText(progress(5, text(Res.string.setup_step_first_chat)))
      onNodeWithText("Bea").performClick()
      onNodeWithText("Bea").assertIsSelected()

      process.killAndReopen()

      awaitText(progress(5, text(Res.string.setup_step_first_chat)))
      onNodeWithText("Bea").assertIsSelected()
      onNodeWithText("Ada").assertIsNotSelected()
    }
  }

  @Test
  fun theSetupKeepsItsStepTypedNameAndPickAcrossProcessDeath() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val bea = library.withAConnectionAndCharacters("Ada", "Bea").last()
      val process = StandInProcess(this, onRestart = library::restart)
      var setup: SetupViewModel? = null
      setContent {
        process.Running {
          library.Show {
            CompositionLocalProvider(LocalViewModelStoreOwner provides rememberSaveableViewModelStoreOwner()) {
              setup = koinViewModel()
            }
          }
        }
      }
      awaitShown({ setup }) { true }
      checkNotNull(setup).on(SetupIntent.Start)
      awaitShown({ setup }) { it.step == SetupStep.You }
      checkNotNull(setup).on(SetupIntent.TypeName("Robin"))
      awaitShown({ setup }) { it.name.typed == "Robin" }

      setup = null
      process.killAndReopen()

      awaitShown({ setup }) { true }
      val restoredOnYou = checkNotNull(setup).state.value as SetupState.Shown
      assertEquals(SetupStep.You to "Robin", restoredOnYou.step to restoredOnYou.name.typed)

      checkNotNull(setup).on(SetupIntent.Next)
      awaitShown({ setup }) { it.step == SetupStep.FirstChat }
      checkNotNull(setup).on(SetupIntent.Pick(bea))
      awaitShown({ setup }) { it.picked == bea }

      setup = null
      process.killAndReopen()

      awaitShown({ setup }) { true }
      val restoredOnFirstChat = checkNotNull(setup).state.value as SetupState.Shown
      assertEquals(SetupStep.FirstChat to "Bea", restoredOnFirstChat.step to restoredOnFirstChat.pickedCharacter?.name)
    }
  }
}
