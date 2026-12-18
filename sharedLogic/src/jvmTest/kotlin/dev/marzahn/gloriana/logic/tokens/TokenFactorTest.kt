package dev.marzahn.gloriana.logic.tokens

import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.of
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

internal fun estimate(tokens: Int) = TokenCount(tokens, CountKind.Estimate)

class TokenFactorTest {
  private val validFactor = Arb.double(TokenFactor.Bounds.start, TokenFactor.Bounds.endInclusive, includeNaNs = false)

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
  fun aReplyWithoutBothCountsLeavesTheFactor() = runTest {
    val nonPositiveLong = Arb.choice(Arb.of(0L), Arb.long(-1_000L..-1L))
    val nonPositiveInt = Arb.choice(Arb.of(0), Arb.int(-1_000..-1))
    val missingCount = Arb.choice(
      Arb.bind(nonPositiveLong, Arb.int(1..10_000), ::Pair),
      Arb.bind(Arb.long(1L..10_000L), nonPositiveInt, ::Pair),
      Arb.bind(nonPositiveLong, nonPositiveInt, ::Pair),
    )
    checkAll(100, validFactor, missingCount) { value, (reported, sent) ->
      val factor = TokenFactor.of(value)
      assertEquals(factor, factor.calibrated(reported = reported, sent = estimate(sent)))
    }
  }

  @Test
  fun calibrationAlwaysStaysWithinBounds() = runTest {
    checkAll(100, validFactor, Arb.long(1L..Long.MAX_VALUE), Arb.int(1..100_000)) { value, reported, sent ->
      val calibrated = TokenFactor.of(value).calibrated(reported = reported, sent = estimate(sent))
      assertTrue(calibrated.value in TokenFactor.Bounds, "$calibrated out of bounds")
    }
    assertEquals(
      TokenFactor.Bounds.endInclusive,
      TokenFactor.of(1.3).calibrated(reported = Long.MAX_VALUE, sent = estimate(1)).value,
    )
    assertEquals(
      TokenFactor.Bounds.start,
      TokenFactor.of(TokenFactor.Bounds.start).calibrated(reported = 1, sent = estimate(10_000)).value,
    )
  }

  @Test
  fun aStoredValueThatIsNoFactorReadsAsNeutral() = runTest {
    val nonPositiveOrNonFinite = Arb.choice(
      Arb.double(-1_000.0, 0.0, includeNaNs = false),
      Arb.of(0.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY),
    )
    checkAll(50, nonPositiveOrNonFinite) { raw ->
      assertEquals(TokenFactor.Neutral, TokenFactor.stored(raw))
    }
  }

  @Test
  fun aStoredFactorOutsideTheBoundsReadsAsTheNearestBound() = runTest {
    val outOfBounds = Arb.choice(
      Arb.double(1e-6, TokenFactor.Bounds.start - 1e-6, includeNaNs = false),
      Arb.double(TokenFactor.Bounds.endInclusive + 1e-6, 1_000.0, includeNaNs = false),
    )
    checkAll(100, outOfBounds) { raw ->
      val expected = if (raw < TokenFactor.Bounds.start) TokenFactor.Bounds.start else TokenFactor.Bounds.endInclusive
      assertEquals(expected, TokenFactor.stored(raw).value)
    }
  }

  @Test
  fun aFactorIsNeverMadeFromAValueOutsideTheBounds() = runTest {
    val outside = Arb.choice(
      Arb.double(-100.0, TokenFactor.Bounds.start - 1e-6, includeNaNs = false),
      Arb.double(TokenFactor.Bounds.endInclusive + 1e-6, 100.0, includeNaNs = false),
      Arb.of(0.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY),
    )
    checkAll(50, outside) { unusable ->
      assertFailsWith<IllegalArgumentException>(unusable.toString()) { TokenFactor.of(unusable) }
    }
  }
}
