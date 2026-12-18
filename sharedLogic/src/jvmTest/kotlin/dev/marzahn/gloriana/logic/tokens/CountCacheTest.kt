package dev.marzahn.gloriana.logic.tokens

import kotlin.test.Test
import kotlin.test.assertEquals

class CountCacheTest {
  @Test
  fun aTextIsCountedOncePerEncoding() {
    val cache = CountCache(capacity = 10)
    var counted = 0
    val count = { counted++; 7 }

    cache.getOrPut(CountKey.of("hello", TokenEncoding.O200kBase), count)
    cache.getOrPut(CountKey.of("hello", TokenEncoding.O200kBase), count)
    cache.getOrPut(CountKey.of("hello", TokenEncoding.Cl100kBase), count)
    cache.getOrPut(CountKey.of("hello!", TokenEncoding.O200kBase), count)

    assertEquals(3, counted)
  }

  @Test
  fun theLeastRecentlyUsedCountLeavesAtCapacity() {
    val cache = CountCache(capacity = 2)
    var counted = 0
    val count = { counted++; 1 }

    cache.getOrPut(CountKey.of("a", TokenEncoding.O200kBase), count)
    cache.getOrPut(CountKey.of("b", TokenEncoding.O200kBase), count)
    cache.getOrPut(CountKey.of("a", TokenEncoding.O200kBase), count)
    cache.getOrPut(CountKey.of("c", TokenEncoding.O200kBase), count)
    cache.getOrPut(CountKey.of("a", TokenEncoding.O200kBase), count)

    assertEquals(3, counted)
    cache.getOrPut(CountKey.of("b", TokenEncoding.O200kBase), count)
    assertEquals(4, counted)
  }
}
