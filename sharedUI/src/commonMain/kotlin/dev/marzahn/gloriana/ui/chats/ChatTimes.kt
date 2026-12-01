package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

interface LocalTimeFormats {
  fun utcOffsetSeconds(at: Instant): Int

  fun time(at: Instant): String

  fun weekday(at: Instant): String

  fun shortDate(at: Instant): String

  fun longDate(at: Instant): String
}

@Composable
expect fun rememberLocalTimeFormats(): LocalTimeFormats

private const val DAYS_SHOWN_AS_WEEKDAY = 6
private val SecondsPerDay = 1.days.inWholeSeconds

@Composable
fun rememberChatTimes(clock: Clock = Clock.System): ChatTimes {
  val formats = rememberLocalTimeFormats()
  return remember(formats, clock) { ChatTimes(formats, clock) }
}

class ChatTimes(private val formats: LocalTimeFormats, private val clock: Clock) {
  fun isToday(at: Instant): Boolean = daysBeforeToday(at) <= 0

  fun rowTime(at: Instant): String = when (daysBeforeToday(at)) {
    in Long.MIN_VALUE..0 -> formats.time(at)
    in 1..DAYS_SHOWN_AS_WEEKDAY -> formats.weekday(at)
    else -> formats.shortDate(at)
  }

  fun date(at: Instant): String = formats.longDate(at)

  fun time(at: Instant): String = formats.time(at)

  private fun daysBeforeToday(at: Instant): Long = localDay(clock.now()) - localDay(at)

  private fun localDay(at: Instant): Long =
    (at.epochSeconds + formats.utcOffsetSeconds(at)).floorDiv(SecondsPerDay)
}
