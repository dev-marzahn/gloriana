package dev.marzahn.gloriana.logic.tokens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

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

  @Test
  fun aFactorThatWouldOverflowStaysWhereItWas() {
    val huge = TokenFactor.of(Double.MAX_VALUE / 2)

    assertEquals(huge, huge.calibrated(reported = Long.MAX_VALUE, sent = estimate(1)))
  }

  @Test
  fun aStoredValueThatIsNoFactorReadsAsNeutral() {
    val unusable = listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)

    assertEquals(unusable.map { TokenFactor.Neutral }, unusable.map(TokenFactor::stored))
  }

  @Test
  fun aFactorIsNeverMadeFromAValueThatIsNoFactor() {
    for (unusable in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
      assertFailsWith<IllegalArgumentException>(unusable.toString()) { TokenFactor.of(unusable) }
    }
  }
}
