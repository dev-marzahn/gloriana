package dev.marzahn.gloriana.ui.rendering.web.live

import dev.marzahn.gloriana.ui.rendering.web.document.CssEasing
import kotlin.math.roundToInt

internal const val MAX_CLOSING_SAMPLE_LAG_MS = 50L
internal const val MAX_CLOSING_STEP_JITTER_MS = 10L
private const val STEP_ROUNDING_SLACK_FACTOR = 2

internal data class HeightSample(val heightPx: Int, val atMs: Long)

internal fun followsClosingCurve(
  samples: List<HeightSample>,
  tapAtMs: Long,
  easing: CssEasing,
  tolerancePx: Int = HEIGHT_TOLERANCE_PX,
  maxLagMs: Long = MAX_CLOSING_SAMPLE_LAG_MS,
  maxStepJitterMs: Long = MAX_CLOSING_STEP_JITTER_MS,
): Boolean {
  if (samples.isEmpty()) return false
  val openHeight = samples.first().heightPx
  val closedHeight = samples.last().heightPx
  val moving = samples.dropWhile { it.heightPx == openHeight }
  val firstMoving = moving.firstOrNull()
  val curve = ClosingCurve(openHeight, closedHeight, easing, tolerancePx, maxLagMs, maxStepJitterMs)
  val steps = samples.zipWithNext()
  return firstMoving != null &&
    openHeight > closedHeight &&
    tapAtMs <= firstMoving.atMs &&
    moving.any { it.heightPx > closedHeight + tolerancePx } &&
    steps.all { (before, after) -> curve.fitsStep(before, after) } &&
    (tapAtMs..firstMoving.atMs).any { startMs ->
      moving.all { curve.fitsSample(it, startMs) }
    }
}

private class ClosingCurve(
  openHeight: Int,
  private val closedHeight: Int,
  easing: CssEasing,
  private val tolerancePx: Int,
  private val maxLagMs: Long,
  private val maxStepJitterMs: Long,
) {
  private val durationMs = easing.durationMs.coerceAtLeast(0L).toInt()
  private val heightsByMs = IntArray(durationMs + 1) { ms ->
    expectedClosingHeight(openHeight, closedHeight, easing, ms.toLong())
  }
  private val stepRoundingSlackPx = tolerancePx * STEP_ROUNDING_SLACK_FACTOR

  fun fitsSample(sample: HeightSample, startMs: Long): Boolean {
    val elapsedMs = sample.atMs - startMs
    val latestPx = heightAt(elapsedMs)
    val earliestPx = heightAt((elapsedMs - maxLagMs).coerceAtLeast(0L))
    return sample.heightPx in (latestPx - tolerancePx)..(earliestPx + tolerancePx)
  }

  fun fitsStep(before: HeightSample, after: HeightSample): Boolean {
    val drop = before.heightPx - after.heightPx
    if (drop <= tolerancePx) return true
    val spanMs = (after.atMs - before.atMs).coerceAtLeast(0L) + maxStepJitterMs
    val maxCurveDropPx = (0..durationMs).maxOf { atMs ->
      heightsByMs[atMs] - heightAt(atMs + spanMs)
    }
    return drop <= maxCurveDropPx + stepRoundingSlackPx
  }

  private fun heightAt(elapsedMs: Long): Int =
    if (durationMs <= 0 || elapsedMs >= durationMs) {
      closedHeight
    } else {
      heightsByMs[elapsedMs.coerceAtLeast(0L).toInt()]
    }
}

internal fun expectedClosingHeight(from: Int, to: Int, easing: CssEasing, elapsedMs: Long): Int {
  if (easing.durationMs <= 0L || elapsedMs >= easing.durationMs) return to
  val fraction = elapsedMs.coerceAtLeast(0L).toFloat() / easing.durationMs
  return (from + (to - from) * easing.at(fraction)).roundToInt().coerceAtLeast(to)
}
