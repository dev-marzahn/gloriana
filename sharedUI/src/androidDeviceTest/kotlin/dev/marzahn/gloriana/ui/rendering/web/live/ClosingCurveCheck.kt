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
): Boolean = closingCurveFailure(samples, tapAtMs, easing, tolerancePx, maxLagMs, maxStepJitterMs) == null

internal fun closingCurveFailure(
  samples: List<HeightSample>,
  tapAtMs: Long,
  easing: CssEasing,
  tolerancePx: Int = HEIGHT_TOLERANCE_PX,
  maxLagMs: Long = MAX_CLOSING_SAMPLE_LAG_MS,
  maxStepJitterMs: Long = MAX_CLOSING_STEP_JITTER_MS,
): String? {
  val openHeight = samples.first().heightPx
  val closedHeight = samples.last().heightPx
  val moving = samples.dropWhile { it.heightPx == openHeight }
  val firstMoving = moving.firstOrNull()
  return when {
    firstMoving == null -> "Departed from closing curve (tapAtMs=$tapAtMs): never moved from ${openHeight}px: $samples"
    openHeight <= closedHeight ->
      "Departed from closing curve (tapAtMs=$tapAtMs): open=${openHeight}px <= closed=${closedHeight}px: $samples"
    tapAtMs > firstMoving.atMs ->
      "Departed from closing curve (tapAtMs=$tapAtMs): moved before tap at ${firstMoving.atMs}ms: $samples"
    moving.none { it.heightPx > closedHeight + tolerancePx } ->
      "Departed from closing curve (tapAtMs=$tapAtMs): no intermediate frame above ${closedHeight}px: $samples"
    else -> ClosingCurve(openHeight, closedHeight, easing, tolerancePx, maxLagMs, maxStepJitterMs)
      .check(samples, moving, tapAtMs, firstMoving.atMs)
  }
}

private class ClosingCurve(
  openHeight: Int,
  private val closedHeight: Int,
  private val easing: CssEasing,
  private val tolerancePx: Int,
  private val maxLagMs: Long,
  private val maxStepJitterMs: Long,
) {
  private val durationMs = easing.durationMs.coerceAtLeast(0L).toInt()
  private val heightsByMs = IntArray(durationMs + 1) { ms ->
    expectedClosingHeight(openHeight, closedHeight, easing, ms.toLong())
  }
  private val stepRoundingSlackPx = tolerancePx * STEP_ROUNDING_SLACK_FACTOR

  fun check(
    samples: List<HeightSample>,
    moving: List<HeightSample>,
    tapAtMs: Long,
    firstMovingAtMs: Long,
  ): String? {
    val badStep = samples.zipWithNext().firstOrNull { (before, after) -> !fitsStep(before, after) }
    return when {
      badStep != null -> {
        val (before, after) = badStep
        val drop = before.heightPx - after.heightPx
        val allowed = maxAllowedDropPx(before, after)
        "Departed from closing curve (fitsStep failed: ${before.heightPx}->${after.heightPx}px " +
          "drop=${drop}px > max=${allowed}px over ${after.atMs - before.atMs}ms, " +
          "tapAtMs=$tapAtMs, durationMs=${easing.durationMs}): ${describe(samples, tapAtMs, firstMovingAtMs)}"
      }
      (tapAtMs..firstMovingAtMs).any { startMs -> moving.all { fitsSample(it, startMs) } } -> null
      else -> {
        val failAtTap = moving.firstOrNull { !fitsSample(it, tapAtMs) }
        val failAtMove = moving.firstOrNull { !fitsSample(it, firstMovingAtMs) }
        "Departed from closing curve (fitsSample failed: no startMs in $tapAtMs..$firstMovingAtMs, " +
          "firstFailAtTap=$failAtTap, firstFailAtFirstMoving=$failAtMove, " +
          "tapAtMs=$tapAtMs, durationMs=${easing.durationMs}): ${describe(samples, tapAtMs, firstMovingAtMs)}"
      }
    }
  }

  fun bandAt(elapsedMs: Long): IntRange {
    val latestPx = heightAt(elapsedMs)
    val earliestPx = heightAt((elapsedMs - maxLagMs).coerceAtLeast(0L))
    return (latestPx - tolerancePx)..(earliestPx + tolerancePx)
  }

  fun fitsSample(sample: HeightSample, startMs: Long): Boolean =
    sample.heightPx in bandAt(sample.atMs - startMs)

  fun maxAllowedDropPx(before: HeightSample, after: HeightSample): Int {
    val spanMs = (after.atMs - before.atMs).coerceAtLeast(0L) + maxStepJitterMs
    val maxCurveDropPx = (0..durationMs).maxOf { atMs ->
      heightsByMs[atMs] - heightAt(atMs + spanMs)
    }
    return maxCurveDropPx + stepRoundingSlackPx
  }

  fun fitsStep(before: HeightSample, after: HeightSample): Boolean {
    val drop = before.heightPx - after.heightPx
    return drop <= tolerancePx || drop <= maxAllowedDropPx(before, after)
  }

  fun describe(samples: List<HeightSample>, tapAtMs: Long, firstMovingAtMs: Long): String =
    samples.mapIndexed { index, sample ->
      val prev = samples.getOrNull(index - 1)
      val dtMs = prev?.let { sample.atMs - it.atMs } ?: 0L
      val dropPx = prev?.let { it.heightPx - sample.heightPx } ?: 0
      val tapBand = bandAt(sample.atMs - tapAtMs)
      val moveBand = bandAt(sample.atMs - firstMovingAtMs)
      "${sample.heightPx}px@${sample.atMs - tapAtMs}ms" +
        "(dt=${dtMs}ms,drop=${dropPx}px,tapBand=$tapBand,moveBand=$moveBand)"
    }.joinToString(", ", prefix = "[", postfix = "]")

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
