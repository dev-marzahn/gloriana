package dev.marzahn.gloriana.logic.search.storage

import androidx.paging.PagingSource
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class OffsetPagingSourceTest {
  @Test
  fun refreshAtOffsetFollowedByPrependsLoadsEveryRowWithoutGaps() = runTest {
    val rows = (0 until 300).toList()
    val source = OffsetPagingSource { limit, offset ->
      if (offset >= rows.size) emptyList() else rows.subList(offset, minOf(offset + limit, rows.size))
    }

    val refresh = assertIs<PagingSource.LoadResult.Page<Int, Int>>(
      source.load(PagingSource.LoadParams.Refresh(key = 120, loadSize = 120, placeholdersEnabled = false)),
    )
    assertEquals((120 until 240).toList(), refresh.data)
    assertEquals(120, refresh.prevKey)
    assertEquals(240, refresh.nextKey)

    val collected = mutableListOf<Int>()
    var prevKey = refresh.prevKey
    while (prevKey != null) {
      val page = assertIs<PagingSource.LoadResult.Page<Int, Int>>(
        source.load(PagingSource.LoadParams.Prepend(key = prevKey, loadSize = 40, placeholdersEnabled = false)),
      )
      collected.addAll(0, page.data)
      prevKey = page.prevKey
    }
    collected.addAll(refresh.data)

    assertEquals((0 until 240).toList(), collected)
  }

  @Test
  fun prependNearStartLoadsOnlyRemainingPrefixAndStops() = runTest {
    val rows = (0 until 200).toList()
    val source = OffsetPagingSource { limit, offset ->
      if (offset >= rows.size) emptyList() else rows.subList(offset, minOf(offset + limit, rows.size))
    }

    val refresh = assertIs<PagingSource.LoadResult.Page<Int, Int>>(
      source.load(PagingSource.LoadParams.Refresh(key = 50, loadSize = 120, placeholdersEnabled = false)),
    )
    assertEquals(50, refresh.prevKey)

    val firstPrepend = assertIs<PagingSource.LoadResult.Page<Int, Int>>(
      source.load(PagingSource.LoadParams.Prepend(key = 50, loadSize = 40, placeholdersEnabled = false)),
    )
    assertEquals((10 until 50).toList(), firstPrepend.data)
    assertEquals(10, firstPrepend.prevKey)
    assertEquals(50, firstPrepend.nextKey)

    val secondPrepend = assertIs<PagingSource.LoadResult.Page<Int, Int>>(
      source.load(PagingSource.LoadParams.Prepend(key = 10, loadSize = 40, placeholdersEnabled = false)),
    )
    assertEquals((0 until 10).toList(), secondPrepend.data)
    assertNull(secondPrepend.prevKey)
    assertEquals(10, secondPrepend.nextKey)
  }
}
