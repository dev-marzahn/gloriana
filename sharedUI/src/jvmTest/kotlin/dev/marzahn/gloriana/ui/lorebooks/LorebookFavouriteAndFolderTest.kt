package dev.marzahn.gloriana.ui.lorebooks

import androidx.lifecycle.ViewModelStore
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.desktopGlorianaDatabase
import dev.marzahn.gloriana.logic.testing.ClosingGuardDriver
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.koin.dsl.module
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val FAVOURITE_QUERY = "SELECT favourite FROM lorebooks WHERE id"
private const val FOLDER_QUERY = "SELECT folderId FROM lorebooks WHERE id"

@OptIn(ExperimentalCoroutinesApi::class)
class LorebookFavouriteAndFolderTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  @Test
  fun `editing a draft doesn't query its favourite or folder again`() {
    val driver = QueryRecordingDriver()
    val recorded = module {
      single<GlorianaDatabase> {
        desktopGlorianaDatabase(get<LibraryDirectory>().path(), ClosingGuardDriver(driver))
      }
    }
    LiveLibrary.use(extraModule = recorded) { library ->
      val tides = library.folder("Tides")
      val harbor = library.lorebook("Old Harbor", tides, favourite = true)
      library.restart()

      library.onPage { page ->
        page.show(LorebookRoute(harbor))
        page.isFavourite.await { it }
        page.currentFolderId.await { it == tides }
        val whenOpened = driver.favouriteAndFolderQueries()
        assertEquals(setOf(FAVOURITE_QUERY, FOLDER_QUERY), whenOpened.toSet())

        listOf("Old Harbour", "Old Harbour T", "Old Harbour Town").forEach { typed ->
          page.on(LorebookIntent.Edit(LorebookEdit.SetName(typed)))
          page.state.await { it is LorebookPageState.Shown && it.draft.name == typed }
          library.koin.get<FolderRepository>().folder(tides).first()
        }

        assertEquals(whenOpened, driver.favouriteAndFolderQueries())
      }
    }
  }

  @Test
  fun `another lorebook opened on the page shows its own favourite and folder`() = LiveLibrary.use { library ->
    val tides = library.folder("Tides")
    val ruins = library.folder("Ruins")
    val harbor = library.lorebook("Old Harbor", tides, favourite = true)
    val keep = library.lorebook("Sunken Keep", ruins, favourite = false)

    library.onPage { page ->
      page.show(LorebookRoute(harbor))
      page.isFavourite.await { it }
      page.currentFolderId.await { it == tides }

      page.show(LorebookRoute(keep))
      page.currentFolderId.await { it == ruins }
      page.isFavourite.await { !it }
    }
  }

  @Test
  fun `a new lorebook saved for the first time shows its own favourite and folder`() = LiveLibrary.use { library ->
    val tides = library.folder("Tides")
    val opening = Opening.fresh(UuidV7IdFactory)

    library.onPage { page ->
      page.show(NewLorebookRoute(opening, targetFolderId = tides))
      page.state.await { it is LorebookPageState.Shown }
      page.on(LorebookIntent.Edit(LorebookEdit.SetName("Old Harbor")))
      page.on(LorebookIntent.Save)
      page.currentFolderId.await { it == tides }

      page.toggleFavourite(opening.id, "Old Harbor")
      page.isFavourite.await { it }
    }
  }

  private fun LiveLibrary.folder(name: String): Uuid = runBlocking {
    assertIs<FolderCreateResult.Created>(koin.get<FolderRepository>().create(LibraryItemKind.Lorebook, name)).folder.id
  }

  private fun LiveLibrary.lorebook(name: String, folder: Uuid, favourite: Boolean): Uuid = runBlocking {
    val lorebook = Lorebook(Uuid.random(), name, global = false, entries = emptyList())
    assertIs<LorebookSaveResult.Saved>(koin.get<LorebookRepository>().create(lorebook, folder))
    koin.get<FavouriteRepository>().setFavourite(FavouriteKind.Lorebook, lorebook.id, favourite)
    lorebook.id
  }

  private fun LiveLibrary.onPage(steps: suspend (LorebookViewModel) -> Unit) = runBlocking {
    val store = ViewModelStore()
    val page = koin.get<LorebookViewModel>().also { store.put("page", it) }
    val shown = launch(Dispatchers.Main) {
      launch { page.state.collect {} }
      launch { page.isFavourite.collect {} }
      launch { page.currentFolderId.collect {} }
    }
    try {
      steps(page)
    } finally {
      shown.cancelAndJoin()
      store.clear()
    }
  }

  private suspend fun <T> Flow<T>.await(expected: (T) -> Boolean): T = withTimeout(WAIT_MILLIS) { first(expected) }
}

private class QueryRecordingDriver(
  private val driver: SQLiteDriver = BundledSQLiteDriver(),
) : SQLiteDriver by driver {
  private val queries = CopyOnWriteArrayList<String>()

  fun favouriteAndFolderQueries(): List<String> =
    queries.mapNotNull { sql -> listOf(FAVOURITE_QUERY, FOLDER_QUERY).firstOrNull(sql::startsWith) }

  override fun open(fileName: String): SQLiteConnection = Connection(driver.open(fileName))

  private inner class Connection(private val connection: SQLiteConnection) : SQLiteConnection by connection {
    override fun prepare(sql: String): SQLiteStatement = ReusedStatement(sql, connection.prepare(sql))
  }

  private inner class ReusedStatement(
    private val sql: String,
    private val statement: SQLiteStatement,
  ) : SQLiteStatement by statement {
    override fun bindBlob(index: Int, value: ByteArray) {
      queries += sql
      statement.bindBlob(index, value)
    }
  }
}
