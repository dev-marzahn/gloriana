package dev.marzahn.gloriana.logic.prompt.macros

import kotlin.math.abs

private const val MINUTES_PER_HOUR = 60
private const val SECONDS_PER_MINUTE = 60
private const val HOURS_PER_HALF_DAY = 12
private const val OFFSET_IN_HOURS_BELOW = 16
private const val MAX_OFFSET_MINUTES = 24 * MINUTES_PER_HOUR

private val monthNames = listOf(
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
)

private val weekdayNames = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

private val utcOffsetArgument = Regex("""^UTC([+-]\d+)$""")

internal class ClockFace(
  val year: Int,
  val month: Int,
  val day: Int,
  val isoWeekday: Int,
  val hour: Int,
  val minute: Int,
)

internal expect fun ClockReading.faceAt(utcOffsetSeconds: Int): ClockFace

internal fun ClockReading.face(): ClockFace = faceAt(utcOffsetSeconds)

internal fun ClockFace.shortTime(): String {
  val hourOnDial = (hour % HOURS_PER_HALF_DAY).takeIf { it != 0 } ?: HOURS_PER_HALF_DAY
  val half = if (hour < HOURS_PER_HALF_DAY) "AM" else "PM"
  return "$hourOnDial:${minute.toString().padStart(2, '0')} $half"
}

internal fun ClockFace.longDate(): String = "${monthNames[month - 1]} $day, $year"

internal fun ClockFace.weekdayName(): String = weekdayNames[isoWeekday - 1]

internal fun utcOffsetSeconds(argument: String): Int? = utcOffsetArgument.find(argument)
  ?.groupValues?.get(1)
  ?.toIntOrNull()
  ?.let { offset -> if (abs(offset) < OFFSET_IN_HOURS_BELOW) offset * MINUTES_PER_HOUR else offset }
  ?.takeIf { abs(it) <= MAX_OFFSET_MINUTES }
  ?.let { it * SECONDS_PER_MINUTE }
