package dev.marzahn.gloriana.ui.state

import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import dev.marzahn.gloriana.ui.library.LibraryState
import dev.marzahn.gloriana.ui.library.LibraryViewModel
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lorebooks.LorebooksViewModel
import dev.marzahn.gloriana.ui.personas.PersonasViewModel
import dev.marzahn.gloriana.ui.presets.PresetsViewModel
import dev.marzahn.gloriana.ui.regexscripts.RegexSetIntent
import dev.marzahn.gloriana.ui.regexscripts.RegexSetPageState
import dev.marzahn.gloriana.ui.regexscripts.RegexSetRoute
import dev.marzahn.gloriana.ui.regexscripts.RegexSetViewModel
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class FailedReadsShowTheErrorStateTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  @Test
  fun `folders that can't be read show the Personas error until Retry`() = LiveLibrary.use { library ->
    val list = library.viewModel<PersonasViewModel>()
    library.failsUntilRetried(
      "folders",
      RetriedRead(list.listing, Listing.CouldNotLoad, { it is Listing.Loaded }, list::retry),
    )
  }

  @Test
  fun `folders that can't be read show the Lorebooks error until Retry`() = LiveLibrary.use { library ->
    val list = library.viewModel<LorebooksViewModel>()
    library.failsUntilRetried(
      "folders",
      RetriedRead(list.listing, Listing.CouldNotLoad, { it is Listing.Loaded }, list::retry),
    )
  }

  @Test
  fun `folders that can't be read show the Presets error until Retry`() = LiveLibrary.use { library ->
    val list = library.viewModel<PresetsViewModel>()
    val listing = list.state.map { it.listing }
    library.failsUntilRetried(
      "folders",
      RetriedRead(listing, Listing.CouldNotLoad, { it is Listing.Loaded }, list::retry),
    )
  }

  @Test
  fun `a Regex set whose chats can't be counted shows its page error until Retry`() = LiveLibrary.use { library ->
    val set = RegexSet(UuidV7IdFactory.newId(), "Status panels")
    runBlocking { library.koin.get<RegexSetRepository>().save(set) }
    val page = library.viewModel<RegexSetViewModel>()
    page.show(RegexSetRoute(set.id))
    library.failsUntilRetried(
      "chat_regex_sets",
      RetriedRead(
        page.state,
        RegexSetPageState.CouldNotLoad,
        { it is RegexSetPageState.Shown },
        { page.on(RegexSetIntent.Retry) },
      ),
    )
  }

  @Test
  fun `Characters that can't be read or counted show the error, and Retry marks the favourite again`() =
    LiveLibrary.use { library ->
      runBlocking {
        val ada = library.importedCharacter("Ada")
        library.koin.get<FavouriteRepository>().setFavourite(FavouriteKind.Character, ada, true)
      }
      library.makeUnreadable("characters")
      val list = library.viewModel<LibraryViewModel>()
      list.filters.toggleFavourites()
      library.marksTheFavouriteAfterRetry(
        "characters",
        list.searches.results,
        RetriedRead(
          list.state,
          LibraryState.CouldNotLoad,
          { state -> state is LibraryState.Shown && state.tiles.single().favourite && state.totalCharacters == 1 },
          list::retry,
        ),
      )
    }

  @Test
  fun `Personas that can't be read show the error, and Retry marks the favourite again`() =
    LiveLibrary.use { library ->
      val ada = library.createdPersona("Ada")
      runBlocking { library.koin.get<FavouriteRepository>().setFavourite(FavouriteKind.Persona, ada.id, true) }
      library.makeUnreadable("personas")
      val list = library.viewModel<PersonasViewModel>()
      list.filters.toggleFavourites()
      library.marksTheFavouriteAfterRetry(
        "personas",
        list.searches.results,
        RetriedRead(
          list.listing,
          Listing.CouldNotLoad,
          { listing -> listing is Listing.Loaded && listing.items.any { it.id == ada.id && it.favourite } },
          list::retry,
        ),
      )
    }

  private class RetriedRead<S>(
    private val states: Flow<S>,
    private val failed: S,
    private val isRecovered: (S) -> Boolean,
    private val retry: () -> Unit,
  ) {
    suspend fun awaitFailed() = withTimeout(WAIT_MILLIS) { states.first { it == failed } }

    suspend fun retryUntilRecovered() {
      retry()
      withTimeout(WAIT_MILLIS) { states.first(isRecovered) }
    }
  }

  private fun LiveLibrary.marksTheFavouriteAfterRetry(
    unreadableTable: String,
    searchResults: Flow<Any>,
    read: RetriedRead<*>,
  ) = runBlocking {
    keptOnScreenOnceFavouritesAreRead(searchResults)
    read.awaitFailed()

    makeReadableAgain(unreadableTable)
    read.retryUntilRecovered()
    coroutineContext.cancelChildren()
  }

  private suspend fun CoroutineScope.keptOnScreenOnceFavouritesAreRead(searchResults: Flow<Any>) {
    val favouritesRead = CompletableDeferred<Unit>()
    launch { searchResults.collect { favouritesRead.complete(Unit) } }
    withTimeout(WAIT_MILLIS) { favouritesRead.await() }
  }

  private fun LiveLibrary.failsUntilRetried(table: String, read: RetriedRead<*>) = runBlocking {
    hideColumnsOf(table)
    RecordedFallbacks().use { fallbacks ->
      read.awaitFailed()
      assertContains(fallbacks.entries.single(), "SQLiteException")

      showColumnsAgain(table)
      read.retryUntilRecovered()
    }
  }
}
