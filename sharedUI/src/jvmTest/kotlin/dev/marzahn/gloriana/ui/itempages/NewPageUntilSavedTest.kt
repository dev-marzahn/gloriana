package dev.marzahn.gloriana.ui.itempages

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class NewPageUntilSavedTest {
  private data class Session(val typed: String, val savedAs: Int? = null)

  @Test
  fun showsTheNewPageForEachSessionUntilItIsSavedThenFollowsTheSavedPage() = runTest {
    val sessions = MutableStateFlow(Session("A"))
    val pages = sessions.newPageUntilSaved(
      savedAs = Session::savedAs,
      savedPage = { id -> flowOf("saved $id") },
      newPage = { session -> "new ${session.typed}" },
    )

    val seen = mutableListOf<String>()
    val collecting = launch { pages.take(3).toList(seen) }
    testScheduler.runCurrent()
    sessions.value = Session("AB")
    testScheduler.runCurrent()
    sessions.value = Session("AB", savedAs = 7)
    collecting.join()

    assertEquals(listOf("new A", "new AB", "saved 7"), seen)
  }
}
