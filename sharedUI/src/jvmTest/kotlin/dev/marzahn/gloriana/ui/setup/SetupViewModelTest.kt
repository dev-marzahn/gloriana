package dev.marzahn.gloriana.ui.setup

import androidx.lifecycle.SavedStateHandle
import dev.marzahn.gloriana.ui.chats.GreetingCase
import dev.marzahn.gloriana.ui.personas.NameProblem
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.cardFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.koin.core.parameter.parametersOf
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class SetupViewModelTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private fun CoroutineScope.shownSetup(
    library: LiveLibrary,
    saved: SavedStateHandle = SavedStateHandle(),
  ): SetupViewModel {
    val setup = library.viewModel<SetupViewModel> { parametersOf(saved) }
    launch(Dispatchers.Main) { setup.keepImportsOnTheSetup() }
    return setup
  }

  private suspend fun SetupViewModel.shown(until: (SetupState.Shown) -> Boolean = { true }): SetupState.Shown =
    withTimeout(WAIT_MILLIS) { state.filterIsInstance<SetupState.Shown>().first(until) }

  private suspend fun SetupViewModel.reaches(step: SetupStep): SetupState.Shown = shown { it.step == step }

  @Test
  fun aFreshSetupLoadsOnTheWelcomeAndBeginsAtTheConnection() = LiveLibrary.use { library ->
    runBlocking {
      val setup = shownSetup(library)

      val welcome = setup.shown()
      assertEquals(SetupStep.Welcome, welcome.step)
      assertEquals(false, welcome.resumed)

      setup.on(SetupIntent.Start)
      setup.reaches(SetupStep.Connection)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun savingAConnectionAndImportingACardMoveTheSetupOn() = LiveLibrary.use { library ->
    runBlocking {
      val setup = shownSetup(library)
      setup.shown()
      setup.on(SetupIntent.Start)
      setup.reaches(SetupStep.Connection)

      library.created("Work")
      setup.reaches(SetupStep.Character)

      setup.import(listOf(cardFile("Ada", creator = "Lovelace", version = "1.2")))
      setup.reaches(SetupStep.You)
      val imported = setup.shown { it.library.characters.all.isNotEmpty() }.library.characters.all.single()
      assertEquals(Triple("Ada", "Lovelace", "1.2"), Triple(imported.name, imported.creator, imported.version))
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun theOnlyCharactersGreetingIsReadFromItsCardUntilAnotherJoins() = LiveLibrary.use { library ->
    runBlocking {
      val setup = shownSetup(library)

      setup.import(listOf(cardFile("Ada", alternateGreetings = listOf("Back again?"), firstGreeting = "")))
      val alone = setup.shown { it.library.characters.all.size == 1 }.library.characters
      assertEquals(SetupCharacters.One(alone.all.single(), OnlyCharactersGreeting.Read(GreetingCase.PickOne)), alone)

      setup.import(listOf(cardFile("Bea")))
      val joined = setup.shown { it.library.characters.all.size == 2 }.library.characters
      assertEquals(SetupCharacters.Several(joined.all), joined)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aSetupRestoredAfterProcessDeathKeepsItsStepAndMovesOnFromIt() = LiveLibrary.use { library ->
    runBlocking {
      val saved = SavedStateHandle()
      val before = shownSetup(library, saved)
      before.shown()
      before.on(SetupIntent.Start)
      before.reaches(SetupStep.Connection)

      val restored = shownSetup(library, saved.copied())
      assertEquals(SetupStep.Connection, restored.shown().step)
      library.created("Work")
      restored.reaches(SetupStep.Character)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun anImportEndingOnAnotherStepMarksItsStepDoneWithoutMoving() = LiveLibrary.use { library ->
    runBlocking {
      val setup = shownSetup(library)
      setup.toYou()

      setup.import(listOf(cardFile("Ada")))

      val imported = setup.shown { it.library.characters.all.isNotEmpty() }
      assertEquals(SetupStep.You, imported.step)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun anUnreadableLibraryShowsCouldNotLoadUntilARetryReadsIt() = LiveLibrary.use { library ->
    runBlocking {
      library.makeUnreadable("characters")
      val setup = shownSetup(library)
      withTimeout(WAIT_MILLIS) { setup.state.first { it == SetupState.CouldNotLoad } }

      library.makeReadableAgain("characters")
      setup.on(SetupIntent.Retry)

      assertEquals(SetupStep.Welcome, setup.shown().step)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aResumedSetupContinuesAtTheFirstStepNotDone() = LiveLibrary.use { library ->
    runBlocking {
      library.created("Work")
      val setup = shownSetup(library)

      assertEquals(true, setup.shown().resumed)
      setup.on(SetupIntent.Start)
      setup.reaches(SetupStep.Character)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun theNameIsSavedOnTheDefaultPersonaBeforeTheFirstChat() = LiveLibrary.use { library ->
    runBlocking {
      val setup = shownSetup(library)
      setup.toYou()

      setup.on(SetupIntent.TypeName("  "))
      setup.on(SetupIntent.SaveName)
      assertEquals(NameProblem.Empty, setup.shown { it.name.problem != null }.name.problem)

      setup.on(SetupIntent.TypeName("Mira"))
      setup.on(SetupIntent.SaveName)
      setup.reaches(SetupStep.FirstChat)
      assertEquals("Mira", library.defaultPersona().fields.name)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aNameThatCannotBeSavedKeepsTheSetupOnTheNameStep() = LiveLibrary.use { library ->
    runBlocking {
      val setup = shownSetup(library)
      setup.toYou()
      library.refuseChangesTo("personas")

      setup.on(SetupIntent.TypeName("Mira"))
      setup.on(SetupIntent.SaveName)

      val refused = setup.shown { it.name.problem != null }
      assertEquals(NameProblem.NotSaved, refused.name.problem)
      assertEquals(SetupStep.You, refused.step)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aTypedNameSurvivesProcessDeathUntilTheStepChanges() = LiveLibrary.use { library ->
    runBlocking {
      val saved = SavedStateHandle()
      val before = shownSetup(library, saved)
      before.toYou()
      before.on(SetupIntent.TypeName("Mira"))

      val restoredSaved = saved.copied()
      val restored = shownSetup(library, restoredSaved)
      assertEquals("Mira", restored.reaches(SetupStep.You).shownName)

      restored.on(SetupIntent.Back)
      restored.reaches(SetupStep.Character)
      assertEquals(null, shownSetup(library, restoredSaved.copied()).shown().name.typed)
      coroutineContext.cancelChildren()
    }
  }

  @Test
  fun aPickedCharacterSurvivesProcessDeath() = LiveLibrary.use { library ->
    runBlocking {
      val saved = SavedStateHandle()
      val before = shownSetup(library, saved)
      before.import(listOf(cardFile("Ada"), cardFile("Bea")))
      val bea = before.shown { it.library.characters.all.size == 2 }.library.characters.all.single { it.name == "Bea" }
      before.on(SetupIntent.Pick(bea.id))
      before.shown { it.picked == bea.id }

      val restored = shownSetup(library, saved.copied())
      assertEquals("Bea", restored.shown { it.library.characters.all.size == 2 }.pickedCharacter?.name)
      coroutineContext.cancelChildren()
    }
  }

  private fun SavedStateHandle.copied() = SavedStateHandle(keys().associateWith { get<Any>(it) })

  private suspend fun SetupViewModel.toYou() {
    shown()
    on(SetupIntent.Start)
    on(SetupIntent.SkipStep)
    on(SetupIntent.SkipStep)
    reaches(SetupStep.You)
  }
}
