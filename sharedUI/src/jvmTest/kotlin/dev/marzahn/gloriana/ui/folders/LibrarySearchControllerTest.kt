package dev.marzahn.gloriana.ui.folders

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class LibrarySearchControllerTest {
  private val loaded = LoadState.NotLoading(endOfPaginationReached = true)
  private var readable = false

  private fun <T> onceReadable(value: T): Flow<T> = flow {
    if (!readable) throw IOException("unreadable")
    emit(value)
  }

  @HeavyUi
  @Test
  fun `a search that stops leaves the causes of its note and count, and Retry runs both again`() = runComposeUiTest {
    lateinit var searches: LibrarySearchController<String, String, String>
    lateinit var results: LazyPagingItems<String>
    var shownCount = 0
    RecordedFallbacks().use { fallbacks ->
      setContent {
        val scope = rememberCoroutineScope()
        searches = remember {
          LibrarySearchController(
            queries = flowOf("Ad"),
            scope = scope,
            pagesOf = { onceReadable(PagingData.from(listOf("Ada"), LoadStates(loaded, loaded, loaded))) },
            countOf = { onceReadable(1) },
            enrich = { it },
          )
        }
        results = searches.results.collectAsLazyPagingItems()
        val count by searches.count.collectAsState()
        shownCount = count
      }
      waitUntil { results.failedBeforeItsRows && fallbacks.entries.size == 2 }
      fallbacks.entries.forEach { assertContains(it, "IOException") }

      readable = true
      searches.retryWith(results)

      waitUntil { results.itemCount == 1 && shownCount == 1 }
      assertEquals("Ada", results.peek(0))
      assertEquals(2, fallbacks.entries.size)
    }
  }
}
