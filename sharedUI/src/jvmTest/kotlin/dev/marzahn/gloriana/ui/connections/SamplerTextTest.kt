package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.connection.SamplerRange
import dev.marzahn.gloriana.logic.connection.Samplers
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SamplerTextTest {
  private val temperature = Sampler.Temperature
  private val range = SamplerRange.Decimal(0.0..2.0)
  private val stored = SamplerTexts.of(Samplers(temperature = 1.5))

  private fun SamplerTexts.typed(vararg texts: String) =
    texts.fold(this) { all, text -> all.with(temperature, all.typed(temperature, text, range)) }

  @Test
  fun smallDecimalsAreShownInFull() {
    assertEquals("0.0005", 0.0005.shown())
    assertEquals("-0.00012", (-0.00012).shown())
    assertEquals("0.7", 0.7.shown())
    assertEquals("2", 2.0.shown())
  }

  @Test
  fun aMinusSignReadsAsAHyphen() {
    assertEquals(SamplerEntry.Set(-0.5), Sampler.FrequencyPenalty.entry("−0.5"))
  }

  @Test
  fun unreadableOrOutsideTextKeepsTheLastValidAmount() {
    assertEquals(1.5, stored.typed("1.5x").lastValid(temperature))
    assertEquals(0.7, stored.typed("0.7", "5", "5x").lastValid(temperature))
    assertNull(stored.typed("", "x").lastValid(temperature))
  }

  @Test
  fun typingBackAValidAmountLeavesNothingBehind() {
    assertEquals(stored, stored.typed("1.5x", "1.5"))
  }

  @Test
  fun theLastValidAmountOutlivesTheUnreadableEditsAfterIt() {
    val opened = ModelSettingsState.Shown(UnsavedCopy.of(stored, SamplerTexts::sameAs))
    val typed = listOf("0.7", "0.7x", "0.7xy").fold(opened) { page, text -> page.typed(temperature, text) }
    val draft = typed.unsaved.draft

    assertEquals("0.7xy", draft[temperature])
    assertEquals(0.7, draft.lastValid(temperature))
  }
}
