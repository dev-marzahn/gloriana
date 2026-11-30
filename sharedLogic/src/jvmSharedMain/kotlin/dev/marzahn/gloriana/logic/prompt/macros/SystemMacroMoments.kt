package dev.marzahn.gloriana.logic.prompt.macros

import org.koin.core.module.Module
import org.koin.dsl.module
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.random.Random
import kotlin.time.Clock

internal class SystemMacroMoments(private val clock: Clock = Clock.System) : MacroMoments {
  override fun now(): MacroMoment {
    val millis = clock.now().toEpochMilliseconds()
    val offset = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(millis))
    return MacroMoment(ClockReading(millis, offset.totalSeconds), Random.nextLong())
  }
}

internal actual fun ClockReading.faceAt(utcOffsetSeconds: Int): ClockFace {
  val local = Instant.ofEpochMilli(epochMillis).plusSeconds(utcOffsetSeconds.toLong()).atOffset(ZoneOffset.UTC)
  return ClockFace(local.year, local.monthValue, local.dayOfMonth, local.dayOfWeek.value, local.hour, local.minute)
}

internal actual val macroMomentsModule: Module = module {
  single<MacroMoments> { SystemMacroMoments() }
}
