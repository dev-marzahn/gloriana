package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.mutableStateOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SliderAmountTest {
  private val scale = SliderScale(0.0..2.0, SliderStep.Hundredth)
  private val typing = mutableStateOf<String?>(null)
  private var text = ""
  private var shownText = ""

  private fun edits(canUnset: Boolean = true) = SliderEdits(
    SliderAmount(shownText, shownText.toDoubleOrNull(), lastValid = null, canUnset = canUnset),
    scale,
    typing,
    onType = { text = it },
    onChange = { text = it?.toString().orEmpty() },
  )

  private fun type(typed: String) {
    edits().type(typed)
    shownText = text
  }

  @Test
  fun aTypedNumberIsTidiedOnlyOnceTheAmountIsLeft() {
    type("1.50")
    assertEquals("1.50", text)
    assertTrue(edits().isTyping)

    edits().leave()

    assertEquals("1.5", text)
    assertFalse(edits().isTyping)
  }

  @Test
  fun leavingKeepsTextThatIsNoNumberOrIsOutsideTheRangeAsTyped() {
    listOf("1.5x", "5.00", "-0.10").forEach { typed ->
      type(typed)
      edits().leave()
      assertEquals(typed, text)
    }
  }

  @Test
  fun onlyANegativeNumberRestsWithTheMinusSign() {
    assertEquals("−1.55", SliderAmount("-1.55", -1.55, lastValid = null).restingText)
    assertEquals("−3", SliderAmount("-3", -3.0, lastValid = null).restingText)
    listOf("1-2", "-", "-1.5x", "-1e999").forEach { noNumber ->
      assertEquals(noNumber, SliderAmount(noNumber, null, lastValid = -1.0).restingText)
    }
  }

  @Test
  fun aNegativeFractionRefusedForNotBeingWholeRestsWithTheMinusSign() {
    assertEquals("−1.5", SliderAmount("-1.5", null, lastValid = 40.0).restingText)
    assertEquals("−1,5", SliderAmount("-1,5", null, lastValid = 40.0).restingText)
  }

  @Test
  fun leavingBeforeThePageShowsTheLastLetterKeepsThatLetter() {
    type("1")
    edits().type("1.5")

    edits().leave()

    assertEquals("1.5", text)
  }

  @Test
  fun unsettingRightAfterTypingIsNotUndoneByLeaving() {
    type("1.5")

    edits().move(null)
    edits().leave()

    assertEquals("", text)
  }

  @Test
  fun textThatIsNoNumberCanBeUnsetOrReplacedByAMove() {
    type("abc")
    edits().move(null)
    assertEquals("", text)

    type("abc")
    edits().move(1.25)
    assertEquals("1.25", text)
  }

  @Test
  fun anUnreadableAmountKeepsTheLastValidPositionAndIsUnsetWithoutOne() {
    assertEquals(SliderState.Set(1.5), SliderAmount("1.5x", null, lastValid = 1.5).state(scale))
    assertEquals(SliderState.OutOfRange(5.0), SliderAmount("5", 5.0, lastValid = 1.5).state(scale))
    assertEquals(SliderState.NotSent, SliderAmount("5x", null, lastValid = 5.0).state(scale))
    assertEquals(SliderState.NotSent, SliderAmount("", null, lastValid = null).state(scale))
  }
}
