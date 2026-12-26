package dev.marzahn.gloriana.ui.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ChoiceSettingTest {
  private suspend fun <T, F> ChoiceSetting<T, F>.sheet(): ChoiceSheetState<F>? = shown.first().sheet

  @Test
  fun openPickSaveAndCloseFollowOneLifecycle() = runTest {
    val stored = MutableStateFlow("a")
    val confirmed = mutableListOf<String>()
    val setting = ChoiceSetting<String, String>(
      stored,
      save = { choice ->
        stored.value = choice
        null
      },
    )

    assertNull(setting.sheet())
    setting.on(ChoiceSheetIntent.Open)
    assertEquals(ChoiceSheetState(), setting.sheet())

    setting.on(ChoiceSheetIntent.Pick("a")) { confirmed += it }
    assertNull(setting.sheet())
    assertEquals(emptyList(), confirmed)

    setting.on(ChoiceSheetIntent.Open)
    setting.on(ChoiceSheetIntent.Pick("b")) { confirmed += it }
    assertEquals(ShownChoice("b"), setting.shown.first())
    assertEquals(listOf("b"), confirmed)
  }

  @Test
  fun failureKeepsSheetOpenAndInFlightSaveBlocksDismissAndDuplicatePick() = runTest {
    val gate = CompletableDeferred<String?>()
    var saveCalls = 0
    val setting = ChoiceSetting<String, String>(
      MutableStateFlow("a"),
      save = {
        saveCalls++
        gate.await()
      },
    )

    setting.on(ChoiceSheetIntent.Open)
    launch { setting.on(ChoiceSheetIntent.Pick("b")) }
    runCurrent()
    assertEquals(ChoiceSheetState(saving = true), setting.sheet())

    setting.on(ChoiceSheetIntent.Close)
    setting.on(ChoiceSheetIntent.Pick("c"))
    assertEquals(ChoiceSheetState(saving = true), setting.sheet())

    gate.complete("storage full")
    advanceUntilIdle()
    assertEquals(1, saveCalls)
    assertEquals(ChoiceSheetState(failure = "storage full", saving = false), setting.sheet())

    setting.on(ChoiceSheetIntent.Close)
    assertNull(setting.sheet())
  }
}
