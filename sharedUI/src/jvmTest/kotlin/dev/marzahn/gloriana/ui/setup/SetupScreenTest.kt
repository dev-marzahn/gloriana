package dev.marzahn.gloriana.ui.setup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.pushedPages
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_setup
import dev.marzahn.gloriana.ui.resources.create_import
import dev.marzahn.gloriana.ui.resources.destination_chats
import dev.marzahn.gloriana.ui.resources.discard
import dev.marzahn.gloriana.ui.resources.discard_character_title
import dev.marzahn.gloriana.ui.resources.field_model
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.setup_back
import dev.marzahn.gloriana.ui.resources.setup_begin
import dev.marzahn.gloriana.ui.resources.setup_bring_character
import dev.marzahn.gloriana.ui.resources.setup_character_done_one
import dev.marzahn.gloriana.ui.resources.setup_chat_no_character
import dev.marzahn.gloriana.ui.resources.setup_chat_no_character_info
import dev.marzahn.gloriana.ui.resources.setup_chat_one
import dev.marzahn.gloriana.ui.resources.setup_chat_one_empty
import dev.marzahn.gloriana.ui.resources.setup_chat_one_unreadable
import dev.marzahn.gloriana.ui.resources.setup_choose_name
import dev.marzahn.gloriana.ui.resources.setup_connect_model
import dev.marzahn.gloriana.ui.resources.setup_continue
import dev.marzahn.gloriana.ui.resources.setup_go_into_app
import dev.marzahn.gloriana.ui.resources.setup_next
import dev.marzahn.gloriana.ui.resources.setup_progress
import dev.marzahn.gloriana.ui.resources.setup_skip_setup
import dev.marzahn.gloriana.ui.resources.setup_skip_step
import dev.marzahn.gloriana.ui.resources.setup_start_chat
import dev.marzahn.gloriana.ui.resources.setup_step_character
import dev.marzahn.gloriana.ui.resources.setup_step_connection
import dev.marzahn.gloriana.ui.resources.setup_step_first_chat
import dev.marzahn.gloriana.ui.resources.setup_step_you
import dev.marzahn.gloriana.ui.resources.setup_welcome_title
import dev.marzahn.gloriana.ui.resources.setup_write_character
import dev.marzahn.gloriana.ui.resources.setup_you_title
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.resources.start_chat
import dev.marzahn.gloriana.ui.resources.start_chat_character_unreadable
import dev.marzahn.gloriana.ui.resources.start_chat_start
import dev.marzahn.gloriana.ui.testing.BackInput
import dev.marzahn.gloriana.ui.testing.InstallBackInput
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.awaitText
import dev.marzahn.gloriana.ui.testing.backTo
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.waitFor
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L
private const val A_TEMPLATE = "OpenRouter"

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class SetupScreenTest {
  private class Harness(val back: BackInput) {
    lateinit var navigator: ShellNavigator
  }

  private fun ComposeUiTest.showApp(library: LiveLibrary): Harness {
    val harness = Harness(BackInput())
    setContent {
      library.Show {
        InstallBackInput(harness.back)
        harness.navigator = rememberShellNavigator(Destination.Library)
        val gate by koinInject<FirstSetup>().gate.collectAsStateWithLifecycle()
        Box(Modifier.size(400.dp, 700.dp)) {
          GlorianaApp(
            koinEntryProvider(),
            escapeKey = EscapeKey(),
            navigator = harness.navigator,
            setupGate = gate,
            messages = koinInject(),
          )
        }
      }
    }
    return harness
  }

  private fun progress(step: StringResource, number: Int) = text(Res.string.setup_progress, number, 4, text(step))

  private fun backToTheStepBefore() = hasContentDescription(text(Res.string.setup_back)) and hasClickAction()

  private fun ComposeUiTest.click(text: String) = onNodeWithText(text).performClick()

  private fun ComposeUiTest.skipToStep(step: StringResource, number: Int) {
    click(text(Res.string.setup_skip_step))
    awaitText(progress(step, number))
  }

  @Test
  fun skippingTheSetupLandsOnChatsAndEndsIt() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val welcome = text(Res.string.setup_welcome_title)
      val harness = showApp(library)
      awaitText(welcome)

      click(text(Res.string.setup_skip_setup))
      waitForIdle()

      assertEquals(Destination.Chats, harness.navigator.current)
      onNodeWithText(welcome).assertDoesNotExist()
      assertEquals(SetupGate.Ended, library.koin.get<FirstSetup>().gate.value)
    }
  }

  @Test
  fun skippingSetupFromAPushedCharacterPageEndsOnChatsWithNothingPushed() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val harness = showApp(library)
      awaitText(text(Res.string.setup_begin))
      click(text(Res.string.setup_begin))
      awaitText(progress(Res.string.setup_step_connection, 1))
      skipToStep(Res.string.setup_step_character, 2)

      click(text(Res.string.setup_write_character))
      waitFor(backTo(Res.string.back_to_setup))
      click(text(Res.string.setup_skip_setup))

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.koin.get<FirstSetup>().gate.value == SetupGate.Ended }
      waitForIdle()
      assertEquals(Destination.Chats, harness.navigator.current)
      assertEquals(emptyList(), harness.navigator.pushedPages(Destination.Library))
      assertEquals(emptyList(), harness.navigator.pushedPages(Destination.Settings))
    }
  }

  @Test
  fun theAppOpensAFreshLibraryOnTheSetupAndNotAfterItEnds() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val welcome = text(Res.string.setup_welcome_title)
      setContent { library.Show { App() } }
      awaitText(welcome)

      click(text(Res.string.setup_skip_setup))
      awaitText(text(Res.string.destination_chats))
      onNodeWithText(welcome).assertDoesNotExist()
    }
  }

  @Test
  fun aFreshSetupBeginsAtTheConnection() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      showApp(library)
      awaitText(text(Res.string.setup_begin))
      onNodeWithText(text(Res.string.setup_connect_model)).assertExists()
      onNodeWithText(text(Res.string.setup_bring_character)).assertExists()
      onNodeWithText(text(Res.string.setup_choose_name)).assertExists()
      onNodeWithText(text(Res.string.setup_start_chat)).assertExists()

      click(text(Res.string.setup_begin))

      awaitText(progress(Res.string.setup_step_connection, 1))
    }
  }

  @Test
  fun backLeavesAStepButNotTheWelcome() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val welcome = text(Res.string.setup_welcome_title)
      val harness = showApp(library)
      awaitText(welcome)
      onNode(backToTheStepBefore()).assertDoesNotExist()

      harness.back.back()
      waitForIdle()
      onNodeWithText(welcome).assertExists()

      click(text(Res.string.setup_begin))
      awaitText(progress(Res.string.setup_step_connection, 1))
      tap(backToTheStepBefore())
      awaitText(welcome)

      click(text(Res.string.setup_begin))
      awaitText(progress(Res.string.setup_step_connection, 1))
      harness.back.back()
      awaitText(welcome)
    }
  }

  @Test
  fun systemBackOnAPushedConnectionPageClosesThePageAndKeepsTheStep() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val harness = showApp(library)
      awaitText(text(Res.string.setup_begin))
      click(text(Res.string.setup_begin))
      awaitText(A_TEMPLATE)

      click(A_TEMPLATE)
      waitFor(backTo(Res.string.back_to_setup))
      harness.back.back()

      waitUntil(timeoutMillis = WAIT_MILLIS) { harness.navigator.pushedPages(Destination.Settings).isEmpty() }
      awaitText(progress(Res.string.setup_step_connection, 1))
      onNodeWithText(text(Res.string.setup_welcome_title)).assertDoesNotExist()
    }
  }

  private fun ComposeUiTest.saveConnection(library: LiveLibrary): String {
    awaitText(text(Res.string.setup_begin))
    click(text(Res.string.setup_begin))
    awaitText(A_TEMPLATE)
    click(A_TEMPLATE)
    waitFor(backTo(Res.string.back_to_setup))

    val label = hasText(text(Res.string.field_model))
    val model = hasSetTextAction() and (label or hasAnyDescendant(label))
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(model).fetchSemanticsNodes().isNotEmpty() }
    onAllNodes(model).onFirst().performTextReplacement("example/model")
    onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().performClick()

    waitUntil(timeoutMillis = WAIT_MILLIS) { library.connections().isNotEmpty() }
    return text(Res.string.snack_saved, library.connections().single().fields.name)
  }

  @Test
  fun savingTheConnectionClosesItsPageAndMovesOn() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val harness = showApp(library)
      val saved = saveConnection(library)
      assertEquals("example/model", library.connections().single().fields.model)
      awaitText(progress(Res.string.setup_step_character, 2))
      waitUntil(timeoutMillis = WAIT_MILLIS) { harness.navigator.pushedPages(Destination.Settings).isEmpty() }
      awaitText(saved)
      val message = onNodeWithText(saved).fetchSemanticsNode().boundsInRoot
      val primary = onNodeWithText(text(Res.string.create_import)).fetchSemanticsNode().boundsInRoot
      assertTrue(message.bottom <= primary.top, "$message must be above the setup foot starting at $primary")
      skipToStep(Res.string.setup_step_you, 3)
    }
  }

  @Test
  fun savedMessageExpiresWhileTheCharacterPageIsPushed() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      showApp(library)
      val saved = saveConnection(library)
      awaitText(progress(Res.string.setup_step_character, 2))
      awaitText(saved)

      click(text(Res.string.setup_write_character))
      waitFor(backTo(Res.string.back_to_setup))
      waitForIdle()
      mainClock.advanceTimeBy(WAIT_MILLIS)
      tap(backTo(Res.string.back_to_setup))
      awaitText(progress(Res.string.setup_step_character, 2))
      onNodeWithText(saved).assertDoesNotExist()
    }
  }

  @Test
  fun writingACharacterInTheSetupReturnsUnsavedAndAdvancesOnFirstSave() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val harness = showApp(library)
      awaitText(text(Res.string.setup_begin))
      click(text(Res.string.setup_begin))
      awaitText(progress(Res.string.setup_step_connection, 1))
      skipToStep(Res.string.setup_step_character, 2)

      click(text(Res.string.setup_write_character))
      waitFor(backTo(Res.string.back_to_setup))
      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Draft")
      tap(backTo(Res.string.back_to_setup))
      awaitText(text(Res.string.discard_character_title))
      click(text(Res.string.discard))

      waitUntil(timeoutMillis = WAIT_MILLIS) { harness.navigator.pushedPages(Destination.Library).isEmpty() }
      awaitText(progress(Res.string.setup_step_character, 2))
      onNodeWithText(text(Res.string.setup_write_character)).assertExists()
      onNodeWithText(text(Res.string.setup_next)).assertDoesNotExist()

      click(text(Res.string.setup_write_character))
      waitFor(backTo(Res.string.back_to_setup))
      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Ada")
      onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().performClick()

      awaitText(progress(Res.string.setup_step_you, 3))
      waitUntil(timeoutMillis = WAIT_MILLIS) { harness.navigator.pushedPages(Destination.Library).isEmpty() }
      onNodeWithText(text(Res.string.snack_saved, "Ada")).assertDoesNotExist()

      tap(backToTheStepBefore())
      awaitText(text(Res.string.setup_character_done_one, "Ada"))
      onNodeWithText(text(Res.string.setup_next)).assertExists()
      onNodeWithText(text(Res.string.setup_write_character)).assertDoesNotExist()
    }
  }

  @Test
  fun theLastStepWithNoCharacterLetsTheUserGoBackOrWriteOneToStart() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val harness = showApp(library)
      awaitText(text(Res.string.setup_begin))
      click(text(Res.string.setup_begin))
      awaitText(progress(Res.string.setup_step_connection, 1))
      skipToStep(Res.string.setup_step_character, 2)
      skipToStep(Res.string.setup_step_you, 3)
      skipToStep(Res.string.setup_step_first_chat, 4)

      awaitText(text(Res.string.setup_chat_no_character))
      onNodeWithText(text(Res.string.setup_chat_no_character_info)).assertExists()
      onNodeWithText(text(Res.string.setup_go_into_app)).assertExists()
      onNodeWithText(text(Res.string.setup_skip_step)).assertDoesNotExist()

      tap(backToTheStepBefore())
      awaitText(progress(Res.string.setup_step_character, 2))

      skipToStep(Res.string.setup_step_you, 3)
      skipToStep(Res.string.setup_step_first_chat, 4)
      click(text(Res.string.setup_write_character))
      waitFor(backTo(Res.string.back_to_setup))
      onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Ada")
      onAllNodes(hasText(text(Res.string.save)) and hasClickAction()).onFirst().performClick()

      awaitText(text(Res.string.setup_chat_one_empty, "Ada"))
      waitUntil(timeoutMillis = WAIT_MILLIS) { harness.navigator.pushedPages(Destination.Library).isEmpty() }
      onNodeWithText(text(Res.string.snack_saved, "Ada")).assertDoesNotExist()
      click(text(Res.string.start_chat))
      awaitText(text(Res.string.start_chat_start))
      click(text(Res.string.start_chat_start))

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.koin.get<FirstSetup>().gate.value == SetupGate.Ended }
      waitForIdle()
      assertEquals(Destination.Chats, harness.navigator.current)
    }
  }

  @Test
  fun goingIntoTheAppFromTheLastStepEndsTheSetupOnLibraryCharacters() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      val harness = showApp(library)
      awaitText(text(Res.string.setup_begin))
      click(text(Res.string.setup_begin))
      awaitText(progress(Res.string.setup_step_connection, 1))
      skipToStep(Res.string.setup_step_character, 2)
      skipToStep(Res.string.setup_step_you, 3)
      skipToStep(Res.string.setup_step_first_chat, 4)

      click(text(Res.string.setup_go_into_app))

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.koin.get<FirstSetup>().gate.value == SetupGate.Ended }
      waitForIdle()
      assertEquals(Destination.Library, harness.navigator.current)
      assertEquals(LibraryKind.Characters, harness.navigator.libraryKind)
      assertEquals(emptyList(), harness.navigator.pushedPages(Destination.Library))
    }
  }

  @Test
  fun aResumedSetupLeadsFromTheNameToTheFirstChatAndEndsWithIt() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      library.created("Work")
      runBlocking { library.importedCharacter("Ada") }
      val harness = showApp(library)
      awaitText(text(Res.string.setup_continue))

      click(text(Res.string.setup_continue))
      awaitText(text(Res.string.setup_you_title))
      click(text(Res.string.setup_next))
      awaitText(text(Res.string.setup_chat_one, "Ada"))
      click(text(Res.string.start_chat))
      awaitText(text(Res.string.start_chat_start))
      click(text(Res.string.start_chat_start))

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.koin.get<FirstSetup>().gate.value == SetupGate.Ended }
      waitForIdle()
      assertEquals(Destination.Chats, harness.navigator.current)
    }
  }

  @Test
  fun theLastStepSaysTheOnlyCharactersCardCantBeReadAndStartAChatAnswersEveryTap() = runComposeUiTest {
    LiveLibrary.use(firstSetupShown = true) { library ->
      library.created("Work")
      library.makeCardUnreadable(runBlocking { library.importedCharacter("Ada") })
      showApp(library)
      awaitText(text(Res.string.setup_continue))
      click(text(Res.string.setup_continue))
      awaitText(text(Res.string.setup_you_title))
      click(text(Res.string.setup_next))
      awaitText(text(Res.string.setup_chat_one_unreadable, "Ada"))

      val noChatStarted = text(Res.string.start_chat_character_unreadable, "Ada")
      click(text(Res.string.start_chat))
      awaitText(noChatStarted)
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(noChatStarted)).fetchSemanticsNodes().isEmpty() }

      click(text(Res.string.start_chat))
      awaitText(noChatStarted)
    }
  }
}
