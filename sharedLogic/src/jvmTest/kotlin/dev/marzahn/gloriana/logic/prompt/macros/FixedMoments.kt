package dev.marzahn.gloriana.logic.prompt.macros

private const val TUESDAY_2024_03_05_14_07_UTC = 1_709_647_620_000L

val fixedMoment = MacroMoment(ClockReading(TUESDAY_2024_03_05_14_07_UTC, utcOffsetSeconds = 0), seed = 7)

val fixedMoments = MacroMoments { fixedMoment }
