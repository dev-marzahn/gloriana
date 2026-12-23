package dev.marzahn.gloriana.ui.testing

import java.awt.EventQueue
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private val Patience = 5.seconds

class EventThreadTest {
  private class ChecksThatEachPostAnEvent {
    private var count = 0

    fun next(): Int {
      EventQueue.invokeLater {}
      return ++count
    }
  }

  @Test
  fun aConditionIsCheckedAgainAfterEachEvent() {
    val checks = ChecksThatEachPostAnEvent()

    assertTrue(becomesTrueOnEventThread(Patience) { checks.next() == 3 })
  }

  @Test
  fun aConditionThatFailsAfterAnEventFailsTheWaitWithItsOwnError() {
    val checks = ChecksThatEachPostAnEvent()

    assertFailsWith<NoSuchElementException> {
      becomesTrueOnEventThread(Patience) {
        if (checks.next() == 2) throw NoSuchElementException("the panel is gone")
        false
      }
    }
  }
}
