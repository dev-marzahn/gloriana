package dev.marzahn.gloriana.logic.tokens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TokenFactorTest {
  @Test
  fun theFactorSettlesWhereTheEstimateEqualsTheReportedCount() {
    val unscaled = 100
    val reported = 150
    var factor = TokenFactor.Neutral
    repeat(200) {
      val estimated = (factor.value * unscaled).toInt()
      factor = factor.calibrated(reported = reported, estimated = estimated)
    }

    assertEquals(reported, (factor.value * unscaled).toInt())
    assertEquals(factor, factor.calibrated(reported = reported, estimated = reported))
  }

  @Test
  fun eachReplyMovesTheFactorAFifthOfTheWay() {
    assertEquals(1.2, TokenFactor.Neutral.calibrated(reported = 200, estimated = 100).value, 1e-9)
    assertEquals(0.9, TokenFactor.Neutral.calibrated(reported = 50, estimated = 100).value, 1e-9)
  }

  @Test
  fun aReplyWithoutBothCountsLeavesTheFactor() {
    val factor = TokenFactor.of(1.3)

    assertEquals(factor, factor.calibrated(reported = 0, estimated = 100))
    assertEquals(factor, factor.calibrated(reported = 100, estimated = 0))
    assertEquals(factor, factor.calibrated(reported = -5, estimated = 100))
  }

  @Test
  fun aFactorThatWouldOverflowStaysWhereItWas() {
    val huge = TokenFactor.of(Double.MAX_VALUE / 2)

    assertEquals(huge, huge.calibrated(reported = Int.MAX_VALUE, estimated = 1))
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
