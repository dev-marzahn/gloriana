package dev.marzahn.gloriana.ui.chats

import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant

internal class JavaTimeFormats(
  timeOfDay: DateTimeFormatter,
  locale: Locale,
  private val zone: ZoneId = ZoneId.systemDefault(),
) : LocalTimeFormats {
  private val timeOfDay = timeOfDay.withLocale(locale)
  private val weekdayName = DateTimeFormatter.ofPattern("EEE", locale)
  private val short = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale)
  private val long = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)

  override fun utcOffsetSeconds(at: Instant): Int = zone.rules.getOffset(at.toJavaInstant()).totalSeconds

  override fun time(at: Instant): String = timeOfDay.format(at.local())

  override fun weekday(at: Instant): String = weekdayName.format(at.local())

  override fun shortDate(at: Instant): String = short.format(at.local())

  override fun longDate(at: Instant): String = long.format(at.local())

  private fun Instant.local() = toJavaInstant().atZone(zone)
}
