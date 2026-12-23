package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class LongFieldDockTest {
  @Test
  fun eachFieldFocusedInTurnScrollsClearEvenByTheSameDistance() = runTest {
    val dock = LongFieldDock()
    val scrolls = mutableListOf<Float>()
    backgroundScope.launch { dock.keepCaretClear(distanceToClear = { 40f }, scrollBy = { scrolls += it }) }

    repeat(3) {
      dock.dock(DockedField(caretIn = { null }, bar = null))
      Snapshot.sendApplyNotifications()
      runCurrent()
    }

    assertEquals(listOf(40f, 40f, 40f), scrolls)
  }
}
