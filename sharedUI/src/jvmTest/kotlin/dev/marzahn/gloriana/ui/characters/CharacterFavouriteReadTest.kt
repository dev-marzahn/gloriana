package dev.marzahn.gloriana.ui.characters

import androidx.lifecycle.ViewModelStore
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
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
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterFavouriteReadTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  @Test
  fun `a failed read of the favourite shows none and leaves one entry naming the failure`() =
    LiveLibrary.use { library ->
      runBlocking {
        val ada = library.importedCharacter("Ada")
        val store = ViewModelStore()
        val page = library.koin.get<CharacterViewModel>().also { store.put("page", it) }
        library.makeUnreadable("characters")

        RecordedFallbacks().use { fallbacks ->
          val shown = launch(Dispatchers.Main) { page.isFavourite.collect {} }
          page.show(EditedCharacter.Stored(ada))

          assertContains(withTimeout(WAIT_MILLIS) { fallbacks.awaitFirst() }, "SQLiteException")
          shown.cancelAndJoin()
          store.clear()
          assertFalse(page.isFavourite.value)
          assertEquals(1, fallbacks.entries.size)
        }
      }
    }
}
