package dev.marzahn.gloriana.ui.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class SingleChoiceControllerTest {
  @Test
  fun openPickSaveAndCloseFollowOneLifecycle() = runTest {
    var current = "a"
    val saved = mutableListOf<String>()
    val controller = SingleChoiceController<String, String>(
      scope = this,
      current = { current },
      save = { choice ->
        current = choice
        null
      },
      onSaved = { saved += it },
    )

    assertNull(controller.sheet.value)
    controller.on(ChoiceSheetIntent.Open)
    assertEquals(ChoiceSheetState(), controller.sheet.value)

    controller.on(ChoiceSheetIntent.Pick("a"))
    assertNull(controller.sheet.value)
    assertEquals(emptyList(), saved)

    controller.on(ChoiceSheetIntent.Open)
    controller.on(ChoiceSheetIntent.Pick("b"))
    advanceUntilIdle()
    assertNull(controller.sheet.value)
    assertEquals("b", current)
    assertEquals(listOf("b"), saved)
  }

  @Test
  fun failureKeepsSheetOpenAndInFlightSaveBlocksDismissAndDuplicatePick() = runTest {
    val gate = CompletableDeferred<String?>()
    var saveCalls = 0
    val controller = SingleChoiceController<String, String>(
      scope = this,
      current = { "a" },
      save = {
        saveCalls++
        gate.await()
      },
    )

    controller.on(ChoiceSheetIntent.Open)
    controller.on(ChoiceSheetIntent.Pick("b"))
    assertEquals(ChoiceSheetState(saving = true), controller.sheet.value)

    controller.on(ChoiceSheetIntent.Close)
    controller.on(ChoiceSheetIntent.Pick("c"))
    assertEquals(ChoiceSheetState(saving = true), controller.sheet.value)

    gate.complete("storage full")
    advanceUntilIdle()
    assertEquals(1, saveCalls)
    assertEquals(ChoiceSheetState(failure = "storage full", saving = false), controller.sheet.value)

    controller.on(ChoiceSheetIntent.Close)
    assertNull(controller.sheet.value)
  }
}
