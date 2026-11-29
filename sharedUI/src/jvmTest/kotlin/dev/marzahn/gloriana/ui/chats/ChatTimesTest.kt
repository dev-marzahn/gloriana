package dev.marzahn.gloriana.ui.chats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class ChatTimesTest {
  private val formats = object : LocalTimeFormats {
    override fun utcOffsetSeconds(at: Instant) = 0

    override fun time(at: Instant) = "time"

    override fun weekday(at: Instant) = "weekday"

    override fun shortDate(at: Instant) = "date"

    override fun longDate(at: Instant) = "long date"
  }
  private val noon = Instant.parse("2026-03-10T12:00:00Z")
  private var now = noon
  private val times = ChatTimes(
    formats,
    object : Clock {
      override fun now() = now
    },
  )

  @Test
  fun aRowShowsTheTimeTodayTheWeekdayThisWeekAndTheDateBefore() {
    assertEquals("time", times.rowTime(noon - 11.hours))
    assertEquals("weekday", times.rowTime(noon - 1.days))
    assertEquals("weekday", times.rowTime(noon - 6.days))
    assertEquals("date", times.rowTime(noon - 7.days))
  }

  @Test
  fun todayMovesOnWithTheClock() {
    val morning = noon - 3.hours
    assertTrue(times.isToday(morning))

    now = noon + 1.days

    assertFalse(times.isToday(morning))
  }
}
