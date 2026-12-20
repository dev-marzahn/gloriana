package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.ui.text.font.FontFamily
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import dev.marzahn.gloriana.ui.theme.LookFonts
import dev.marzahn.gloriana.ui.theme.defaultLookTokens
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val OPEN_HEIGHT_PX = 1904
private const val CLOSED_HEIGHT_PX = 120
private const val TAP_AT_MS = 1000L

class ClosingCurveCheckTest {
  private val spatialEasing = SectionMotion.of(
    defaultLookTokens(LookFonts(FontFamily.Default, FontFamily.Default, FontFamily.Monospace)).motion,
  ).spatial

  private val recordedHeightsWithReconstructedTimings = listOf(
    HeightSample(1904, 1000L),
    HeightSample(1868, 1012L),
    HeightSample(1690, 1030L),
    HeightSample(1065, 1074L),
    HeightSample(848, 1091L),
    HeightSample(619, 1112L),
    HeightSample(239, 1168L),
    HeightSample(129, 1209L),
    HeightSample(120, 1225L),
  )

  @Test
  fun acceptsRecordedHeightsWithReconstructedTimings() {
    assertTrue(
      followsClosingCurve(recordedHeightsWithReconstructedTimings, tapAtMs = TAP_AT_MS, easing = spatialEasing),
    )
  }

  @Test
  fun rejectsAStalledCloseThatCatchesUpInOneFrame() {
    val stalledThenCaughtUp = recordedHeightsWithReconstructedTimings.map { sample ->
      if (sample.heightPx == 1690) sample.copy(atMs = 1058L) else sample
    }

    assertFalse(followsClosingCurve(stalledThenCaughtUp, tapAtMs = TAP_AT_MS, easing = spatialEasing))
  }

  @Test
  fun rejectsAnOpenStallThatJumpsToMidCurveInOneFrame() {
    val samples = listOf(
      HeightSample(OPEN_HEIGHT_PX, TAP_AT_MS),
      HeightSample(OPEN_HEIGHT_PX, 1058L),
      HeightSample(1065, 1074L),
      HeightSample(848, 1091L),
      HeightSample(619, 1112L),
      HeightSample(239, 1168L),
      HeightSample(129, 1209L),
      HeightSample(CLOSED_HEIGHT_PX, 1225L),
    )

    assertFalse(followsClosingCurve(samples, tapAtMs = TAP_AT_MS, easing = spatialEasing))
  }

  @Test
  fun rejectsAnInstantJumpToClosedHeight() {
    val samples = listOf(
      HeightSample(OPEN_HEIGHT_PX, TAP_AT_MS),
      HeightSample(OPEN_HEIGHT_PX, TAP_AT_MS + 16L),
      HeightSample(CLOSED_HEIGHT_PX, TAP_AT_MS + 32L),
    )

    assertFalse(followsClosingCurve(samples, tapAtMs = TAP_AT_MS, easing = spatialEasing))
  }

  @Test
  fun rejectsATwoStepCloseWithAPlateau() {
    val halfwayPx = (OPEN_HEIGHT_PX + CLOSED_HEIGHT_PX) / 2
    val firstHalf = listOf(0L, 16L, 48L, 100L, 160L, 216L).map { elapsed ->
      HeightSample(
        expectedClosingHeight(OPEN_HEIGHT_PX, halfwayPx, spatialEasing, elapsed),
        TAP_AT_MS + elapsed,
      )
    }
    val samples = firstHalf + listOf(
      HeightSample(halfwayPx, TAP_AT_MS + 250L),
      HeightSample(CLOSED_HEIGHT_PX, TAP_AT_MS + 270L),
    )

    assertFalse(followsClosingCurve(samples, tapAtMs = TAP_AT_MS, easing = spatialEasing))
  }

  @Test
  fun rejectsACurveStretchedOneAndAHalfTimes() {
    val curveTimesMs = listOf(0L, 16L, 40L, 80L, 120L, 160L, 200L, 224L)
    val samples = curveTimesMs.map { curveMs ->
      HeightSample(
        expectedClosingHeight(OPEN_HEIGHT_PX, CLOSED_HEIGHT_PX, spatialEasing, curveMs),
        TAP_AT_MS + (curveMs * 3L) / 2L,
      )
    }

    assertFalse(followsClosingCurve(samples, tapAtMs = TAP_AT_MS, easing = spatialEasing))
  }

  @Test
  fun rejectsASampleAheadOfTheCurve() {
    val samples = listOf(
      HeightSample(1904, TAP_AT_MS),
      HeightSample(1868, TAP_AT_MS + 11L),
      HeightSample(1690, TAP_AT_MS + 29L),
      HeightSample(600, TAP_AT_MS + 45L),
      HeightSample(120, TAP_AT_MS + 224L),
    )

    assertFalse(followsClosingCurve(samples, tapAtMs = TAP_AT_MS, easing = spatialEasing))
  }

  @Test
  fun closingCurveFailureNamesFitsStepAndPrintsBandsForAStalledStep() {
    val stalledThenCaughtUp = recordedHeightsWithReconstructedTimings.map { sample ->
      if (sample.heightPx == 1690) sample.copy(atMs = 1058L) else sample
    }

    val failure = assertNotNull(
      closingCurveFailure(stalledThenCaughtUp, tapAtMs = TAP_AT_MS, easing = spatialEasing),
    )

    assertTrue("fitsStep" in failure, failure)
    assertTrue("tapBand=" in failure, failure)
    assertTrue("moveBand=" in failure, failure)
  }

  @Test
  fun closingCurveFailureNamesFitsSampleAndPrintsBandsForALateStart() {
    val curveTimesMs = listOf(0L, 16L, 40L, 80L, 120L, 160L, 200L, 224L)
    val samples = curveTimesMs.map { curveMs ->
      HeightSample(
        expectedClosingHeight(OPEN_HEIGHT_PX, CLOSED_HEIGHT_PX, spatialEasing, curveMs),
        TAP_AT_MS + (curveMs * 3L) / 2L,
      )
    }

    val failure = assertNotNull(
      closingCurveFailure(samples, tapAtMs = TAP_AT_MS, easing = spatialEasing),
    )

    assertTrue("fitsSample" in failure, failure)
    assertTrue("tapBand=" in failure, failure)
    assertTrue("moveBand=" in failure, failure)
  }
}
