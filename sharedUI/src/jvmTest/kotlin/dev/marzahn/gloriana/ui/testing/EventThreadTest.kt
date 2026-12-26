package dev.marzahn.gloriana.ui.testing

import java.awt.EventQueue
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val HangGuard = 5.seconds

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

    awaitOnEventThread("the third check", HangGuard) { checks.next() == 3 }
  }

  @Test
  fun aConditionThatIsTrueOnlyOnceTheTimeIsUpFailsTheWait() {
    var checks = 0

    assertFailsWith<IllegalStateException> {
      awaitOnEventThread("the second check", Duration.ZERO) { ++checks > 1 }
    }
  }

  @Test
  fun aConditionThatFailsAfterAnEventFailsTheWaitWithItsOwnError() {
    val checks = ChecksThatEachPostAnEvent()

    assertFailsWith<NoSuchElementException> {
      awaitOnEventThread("the panel shows", HangGuard) {
        if (checks.next() == 2) throw NoSuchElementException("the panel is gone")
        false
      }
    }
  }
}
