package dev.marzahn.gloriana.ui.folders

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.CompletableDeferred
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
  private lateinit var searches: LibrarySearchController<String, String, String>
  private lateinit var results: LazyPagingItems<String>
  private var shownCount = 0

  private fun <T> onceReadable(value: T): Flow<T> = flow {
    if (!readable) throw IOException("unreadable")
    emit(value)
  }

  private fun ComposeUiTest.showSearch(countOf: (String) -> Flow<Int>) = setContent {
    val scope = rememberCoroutineScope()
    searches = remember {
      LibrarySearchController(
        queries = flowOf("Ad"),
        scope = scope,
        pagesOf = { onceReadable(PagingData.from(listOf("Ada"), LoadStates(loaded, loaded, loaded))) },
        countOf = countOf,
        enrich = { it },
      )
    }
    results = searches.results.collectAsLazyPagingItems()
    val count by searches.count.collectAsState()
    shownCount = count
  }

  @HeavyUi
  @Test
  fun `a search that stops leaves the causes of its note and count, and Retry runs both again`() = runComposeUiTest {
    RecordedFallbacks().use { fallbacks ->
      showSearch(countOf = { onceReadable(1) })
      waitUntil { results.failedBeforeItsRows && fallbacks.entries.size == 2 }
      fallbacks.entries.forEach { assertContains(it, "IOException") }

      readable = true
      searches.retryWith(results)

      waitUntil { results.itemCount == 1 && shownCount == 1 }
      assertEquals("Ada", results.peek(0))
      assertEquals(2, fallbacks.entries.size)
    }
  }

  @HeavyUi
  @Test
  fun `a count that fails after Retry was tapped while it was still running runs again`() = runComposeUiTest {
    val firstCountFails = CompletableDeferred<Unit>()
    var countReads = 0
    val countFailingOnce = flow {
      countReads++
      if (countReads == 1) {
        firstCountFails.await()
        throw IOException("unreadable")
      }
      emit(1)
    }
    RecordedFallbacks().use { fallbacks ->
      showSearch(countOf = { countFailingOnce })
      waitUntil { results.failedBeforeItsRows && countReads == 1 }

      readable = true
      searches.retryWith(results)
      waitUntil { results.itemCount == 1 }
      firstCountFails.complete(Unit)

      waitUntil { shownCount == 1 }
      assertEquals(2, fallbacks.entries.size)
    }
  }
}
