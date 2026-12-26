package dev.marzahn.gloriana.ui.connections

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.connection.SamplerKind
import dev.marzahn.gloriana.logic.connection.SamplerRange
import dev.marzahn.gloriana.logic.connection.Samplers
import dev.marzahn.gloriana.logic.connection.with
import dev.marzahn.gloriana.ui.components.SliderScale
import dev.marzahn.gloriana.ui.components.SliderStep
import dev.marzahn.gloriana.ui.components.toFiniteNumberOrNull
import dev.marzahn.gloriana.ui.components.toParseableNumber
import dev.marzahn.gloriana.ui.components.withMinusSign
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.error_sampler_no_format
import dev.marzahn.gloriana.ui.resources.error_sampler_number
import dev.marzahn.gloriana.ui.resources.error_sampler_range
import dev.marzahn.gloriana.ui.resources.error_sampler_whole
import dev.marzahn.gloriana.ui.resources.range_at_least
import dev.marzahn.gloriana.ui.resources.range_between
import dev.marzahn.gloriana.ui.resources.range_whole
import dev.marzahn.gloriana.ui.resources.sampler_about_frequency_penalty
import dev.marzahn.gloriana.ui.resources.sampler_about_presence_penalty
import dev.marzahn.gloriana.ui.resources.sampler_about_seed
import dev.marzahn.gloriana.ui.resources.sampler_about_seed_default
import dev.marzahn.gloriana.ui.resources.sampler_about_temperature
import dev.marzahn.gloriana.ui.resources.sampler_about_top_k
import dev.marzahn.gloriana.ui.resources.sampler_about_top_p
import dev.marzahn.gloriana.ui.resources.sampler_frequency_penalty
import dev.marzahn.gloriana.ui.resources.sampler_presence_penalty
import dev.marzahn.gloriana.ui.resources.sampler_seed
import dev.marzahn.gloriana.ui.resources.sampler_temperature
import dev.marzahn.gloriana.ui.resources.sampler_top_k
import dev.marzahn.gloriana.ui.resources.sampler_top_p
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.floor

private const val LARGEST_EXACT_WHOLE = 1e15

sealed interface SamplerEntry {
  data object Unset : SamplerEntry

  data class Set(val value: Number) : SamplerEntry

  data class Unreadable(val error: SamplerError) : SamplerEntry
}

private sealed interface RangedEntry {
  class Valid(val value: Number?) : RangedEntry

  class Outside(val value: Number) : RangedEntry

  class Unreadable(val error: SamplerError) : RangedEntry
}

sealed interface SamplerError {
  data object NotANumber : SamplerError

  data object NotWhole : SamplerError

  data class OutOfRange(val value: Number, val format: ApiFormat, val range: SamplerRange) : SamplerError

  data class NoFormatTakes(val value: Number, val widest: SamplerRange) : SamplerError
}

fun Sampler.entry(text: String): SamplerEntry {
  if (text.isBlank()) return SamplerEntry.Unset
  return when (kind) {
    SamplerKind.Decimal -> text.toFiniteNumberOrNull()?.let(SamplerEntry::Set)
      ?: SamplerEntry.Unreadable(SamplerError.NotANumber)
    SamplerKind.Whole -> text.toParseableNumber().toLongOrNull()?.let(SamplerEntry::Set)
      ?: SamplerEntry.Unreadable(
        if (text.toFiniteNumberOrNull() != null) SamplerError.NotWhole else SamplerError.NotANumber,
      )
  }
}

private fun Sampler.entryWithin(range: SamplerRange, text: String): RangedEntry = when (val entry = entry(text)) {
  SamplerEntry.Unset -> RangedEntry.Valid(null)
  is SamplerEntry.Set ->
    if (range.holds(entry.value)) RangedEntry.Valid(entry.value) else RangedEntry.Outside(entry.value)
  is SamplerEntry.Unreadable -> RangedEntry.Unreadable(entry.error)
}

@Composable
fun Sampler.rowError(
  text: String,
  range: SamplerRange,
  refused: String?,
  outside: (Number) -> SamplerError,
): String? {
  if (range.sliderScale() == null) return refused
  return when (val entry = entryWithin(range, text)) {
    is RangedEntry.Valid -> null
    is RangedEntry.Outside -> outside(entry.value).text()
    is RangedEntry.Unreadable -> entry.error.text()
  }
}

data class TypedAmount(val text: String, val lastValid: Number?)

data class SamplerTexts(private val amounts: Map<Sampler, TypedAmount>) {
  operator fun get(sampler: Sampler): String = amounts[sampler]?.text.orEmpty()

  fun lastValid(sampler: Sampler): Number? = amounts[sampler]?.lastValid

  fun typed(sampler: Sampler, text: String, range: SamplerRange): TypedAmount =
    when (val entry = sampler.entryWithin(range, text)) {
      is RangedEntry.Valid -> TypedAmount(text, entry.value)
      is RangedEntry.Outside, is RangedEntry.Unreadable -> TypedAmount(text, lastValid(sampler))
    }

  fun with(sampler: Sampler, amount: TypedAmount) = SamplerTexts(amounts + (sampler to amount))

  fun entryErrors(only: Set<Sampler> = Sampler.entries.toSet()): Map<Sampler, SamplerError> =
    only.mapNotNull { sampler ->
      (sampler.entry(this[sampler]) as? SamplerEntry.Unreadable)?.let { sampler to it.error }
    }.toMap()

  fun toSamplers(only: Set<Sampler> = Sampler.entries.toSet()): Samplers =
    only.fold(Samplers()) { samplers, sampler -> samplers.with(sampler, valueOf(sampler)) }

  fun valueOf(sampler: Sampler): Number? = (sampler.entry(this[sampler]) as? SamplerEntry.Set)?.value

  fun holdsValue(sampler: Sampler): Boolean = valueOf(sampler) != null

  fun sameAs(other: SamplerTexts): Boolean = byValue() == other.byValue()

  private fun byValue(): Map<Sampler, String> = Sampler.entries.associateWith { sampler ->
    valueOf(sampler)?.shown() ?: this[sampler].trim()
  }

  companion object {
    fun of(samplers: Samplers) = SamplerTexts(
      Sampler.entries.associateWith { sampler ->
        val value = sampler.valueIn(samplers)
        TypedAmount(value?.shown().orEmpty(), value)
      },
    )
  }
}

fun Number.shown(): String {
  if (this is Long) return toString()
  val value = toDouble()
  return when {
    value == floor(value) && abs(value) < LARGEST_EXACT_WHOLE -> value.toLong().toString()
    abs(value) < 1 -> value.toString().withoutNegativeExponent()
    else -> value.toString()
  }
}

private fun String.withoutNegativeExponent(): String {
  val zeros = substringAfter("E-", missingDelimiterValue = "").toIntOrNull() ?: return this
  val sign = if (startsWith('-')) "-" else ""
  val digits = substringBefore('E').filter(Char::isDigit).trimEnd('0')
  return sign + "0." + "0".repeat(zeros - 1) + digits
}

val Sampler.label: StringResource
  get() = when (this) {
    Sampler.Temperature -> Res.string.sampler_temperature
    Sampler.TopP -> Res.string.sampler_top_p
    Sampler.TopK -> Res.string.sampler_top_k
    Sampler.FrequencyPenalty -> Res.string.sampler_frequency_penalty
    Sampler.PresencePenalty -> Res.string.sampler_presence_penalty
    Sampler.Seed -> Res.string.sampler_seed
  }

fun Sampler.widestRange(): SamplerRange = ApiFormat.entries.mapNotNull { it.samplerRanges[this] }.maxBy { it.span }

private val SamplerRange.span: Double
  get() = when (this) {
    is SamplerRange.Decimal -> range.endInclusive - range.start
    is SamplerRange.Whole -> range.last.toDouble() - range.first.toDouble()
  }

private sealed interface RangeShape {
  class Between(val least: String, val most: String) : RangeShape

  class AtLeast(val least: String) : RangeShape

  data object AnyWhole : RangeShape
}

private val SamplerRange.shape: RangeShape
  get() = when (this) {
    is SamplerRange.Decimal -> RangeShape.Between(range.start.signed(), range.endInclusive.signed())
    is SamplerRange.Whole -> when {
      range.first == Long.MIN_VALUE && range.last == Long.MAX_VALUE -> RangeShape.AnyWhole
      range.last == Long.MAX_VALUE -> RangeShape.AtLeast(range.first.signed())
      else -> RangeShape.Between(range.first.signed(), range.last.signed())
    }
  }

fun Number.signed(): String = shown().withMinusSign()

fun SamplerRange.sliderScale(): SliderScale? = when (this) {
  is SamplerRange.Decimal -> SliderScale(range, SliderStep.Hundredth)
  is SamplerRange.Whole ->
    if (range.first == Long.MIN_VALUE || range.last == Long.MAX_VALUE) {
      null
    } else {
      SliderScale(range.first.toDouble()..range.last.toDouble(), SliderStep.Whole)
    }
}

enum class SeedFallback(val about: StringResource) {
  ModelSettings(Res.string.sampler_about_seed),
  Random(Res.string.sampler_about_seed_default),
}

fun Sampler.about(seedFallback: SeedFallback): StringResource = when (this) {
  Sampler.Temperature -> Res.string.sampler_about_temperature
  Sampler.TopP -> Res.string.sampler_about_top_p
  Sampler.TopK -> Res.string.sampler_about_top_k
  Sampler.FrequencyPenalty -> Res.string.sampler_about_frequency_penalty
  Sampler.PresencePenalty -> Res.string.sampler_about_presence_penalty
  Sampler.Seed -> seedFallback.about
}

@Composable
fun rangeText(range: SamplerRange): String = when (val shape = range.shape) {
  is RangeShape.Between -> stringResource(Res.string.range_between, shape.least, shape.most)
  is RangeShape.AtLeast -> stringResource(Res.string.range_at_least, shape.least)
  RangeShape.AnyWhole -> stringResource(Res.string.range_whole)
}

@Composable
fun SamplerError.text(): String = when (this) {
  SamplerError.NotANumber -> stringResource(Res.string.error_sampler_number)
  SamplerError.NotWhole -> stringResource(Res.string.error_sampler_whole)
  is SamplerError.OutOfRange ->
    stringResource(Res.string.error_sampler_range, value.signed(), stringResource(format.label), rangeText(range))
  is SamplerError.NoFormatTakes -> stringResource(Res.string.error_sampler_no_format, value.signed(), rangeText(widest))
}
