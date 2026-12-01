package dev.marzahn.gloriana.logic.tokens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val REPLIES = 100
private const val UNSCALED_PROMPT_TOKENS = 100

internal fun estimate(tokens: Int) = TokenCount(tokens, CountKind.Estimate)

class TokenFactorTest {
  @Test
  fun theFactorSettlesWhereTheEstimateEqualsTheReportedCount() {
    val unscaled = 100
    val reported = 150
    var factor = TokenFactor.Neutral
    repeat(200) {
      val estimated = (factor.value * unscaled).toInt()
      factor = factor.calibrated(reported = reported.toLong(), sent = estimate(estimated))
    }

    assertEquals(reported, (factor.value * unscaled).toInt())
    assertEquals(factor, factor.calibrated(reported = reported.toLong(), sent = estimate(reported)))
  }

  @Test
  fun anExactCountLeavesTheFactor() {
    val factor = TokenFactor.of(1.3)

    assertEquals(factor, factor.calibrated(reported = 200, sent = TokenCount(100, CountKind.Exact)))
  }

  @Test
  fun eachReplyMovesTheFactorAFifthOfTheWay() {
    assertEquals(1.2, TokenFactor.Neutral.calibrated(reported = 200, sent = estimate(100)).value, 1e-9)
    assertEquals(0.9, TokenFactor.Neutral.calibrated(reported = 50, sent = estimate(100)).value, 1e-9)
  }

  @Test
  fun aReplyWithoutBothCountsLeavesTheFactor() {
    val factor = TokenFactor.of(1.3)

    assertEquals(factor, factor.calibrated(reported = 0, sent = estimate(100)))
    assertEquals(factor, factor.calibrated(reported = 100, sent = estimate(0)))
    assertEquals(factor, factor.calibrated(reported = -5, sent = estimate(100)))
  }

  private fun afterRepliesFromAHostReportingAlways(reported: Long): TokenFactor {
    var factor = TokenFactor.Neutral
    repeat(REPLIES) {
      val sent = estimate((factor.value * UNSCALED_PROMPT_TOKENS).toInt())
      factor = factor.calibrated(reported = reported, sent = sent)
    }
    return factor
  }

  @Test
  fun aHostReportingTooFewTokensCannotPushTheFactorBelowItsBound() {
    assertEquals(TokenFactor.Bounds.start, afterRepliesFromAHostReportingAlways(reported = 10).value)
  }

  @Test
  fun aHostReportingTooManyTokensCannotPushTheFactorAboveItsBound() {
    assertEquals(TokenFactor.Bounds.endInclusive, afterRepliesFromAHostReportingAlways(reported = 100_000).value)
  }

  @Test
  fun aHugeReportClampsTheFactorToItsUpperBound() {
    val factor = TokenFactor.of(1.3)

    assertEquals(
      TokenFactor.Bounds.endInclusive,
      factor.calibrated(reported = Long.MAX_VALUE, sent = estimate(1)).value,
    )
  }

  @Test
  fun aStoredValueThatIsNoFactorReadsAsNeutral() {
    val unusable = listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)

    assertEquals(unusable.map { TokenFactor.Neutral }, unusable.map(TokenFactor::stored))
  }

  @Test
  fun aStoredFactorOutsideTheBoundsReadsAsTheNearestBound() {
    assertEquals(TokenFactor.Bounds.start, TokenFactor.stored(0.04).value)
    assertEquals(TokenFactor.Bounds.endInclusive, TokenFactor.stored(25.0).value)
  }

  @Test
  fun aFactorIsNeverMadeFromAValueOutsideTheBounds() {
    for (unusable in listOf(0.0, -1.0, 0.49, 4.01, Double.NaN, Double.POSITIVE_INFINITY)) {
      assertFailsWith<IllegalArgumentException>(unusable.toString()) { TokenFactor.of(unusable) }
    }
  }
}
