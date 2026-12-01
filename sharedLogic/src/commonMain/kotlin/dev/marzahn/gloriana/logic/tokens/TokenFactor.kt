package dev.marzahn.gloriana.logic.tokens

import kotlin.jvm.JvmInline

private const val CALIBRATION_STEP = 0.2

@JvmInline
value class TokenFactor private constructor(val value: Double) {
  fun calibrated(reported: Long, sent: TokenCount): TokenFactor =
    if (sent.kind == CountKind.Exact) this else calibrated(reported, sent.tokens)

  private fun calibrated(reported: Long, estimated: Int): TokenFactor {
    if (reported <= 0 || estimated <= 0) return this
    val next = value * (1 + CALIBRATION_STEP * (reported.toDouble() / estimated - 1))
    return if (next.isUsableFactor()) TokenFactor(next) else this
  }

  companion object {
    val Neutral = TokenFactor(1.0)

    fun of(value: Double): TokenFactor {
      require(value.isUsableFactor()) { "A token factor is finite and above 0, not $value" }
      return TokenFactor(value)
    }

    internal fun stored(value: Double): TokenFactor = if (value.isUsableFactor()) TokenFactor(value) else Neutral
  }
}

private fun Double.isUsableFactor(): Boolean = isFinite() && this > 0
