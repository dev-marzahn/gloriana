package dev.marzahn.gloriana.ui.rendering.web.live

import dev.marzahn.gloriana.ui.rendering.web.SectionClose
import dev.marzahn.gloriana.ui.rendering.web.document.CssEasing
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val MAX_HEIGHT_PX = 12_288
private const val MAX_SURFACE_PIXELS = 16 * 1024 * 1024
private const val MAX_RESIZE_PASSES = 4
private const val ROUNDING_SLACK_PX = 1

internal fun liveHeightLimit(widthPx: Int): Int =
  (MAX_SURFACE_PIXELS / widthPx.coerceAtLeast(1)).coerceIn(1, MAX_HEIGHT_PX)

internal fun liveHeightPx(heightPx: Int, widthPx: Int): Int = heightPx.coerceIn(1, liveHeightLimit(widthPx))

internal class SectionToggles(
  private val window: Duration,
  private val clock: TimeSource = TimeSource.Monotonic,
  val easing: CssEasing? = null,
) {
  @Volatile
  private var last: TimeMark? = null

  fun toggled() {
    last = clock.markNow()
  }

  val moving: Boolean get() = last?.let { it.elapsedNow() < window } == true

  companion object {
    fun of(motion: SectionMotion?, clock: TimeSource = TimeSource.Monotonic): SectionToggles = SectionToggles(
      window = motion?.spatial?.durationMs?.milliseconds ?: Duration.ZERO,
      clock = clock,
      easing = motion?.spatial,
    )
  }
}

internal class ClosingHeight(private val from: Int, private val to: Int, private val easing: CssEasing?) {
  private val durationMs = easing?.durationMs ?: 0L

  fun at(elapsedMs: Long): Int {
    val curve = easing?.takeIf { elapsedMs < durationMs } ?: return to
    return (from + (to - from) * curve.at(elapsedMs.toFloat() / durationMs)).roundToInt()
  }

  fun isDone(elapsedMs: Long): Boolean = elapsedMs >= durationMs
}

internal class LiveClose(
  private val close: SectionClose,
  private val heights: ClosingHeight,
  private val holdAt: (Int) -> Int,
) {
  val running: Boolean get() = !close.ended

  fun step(elapsedMs: Long): Boolean {
    if (!running) return false
    close.show(holdAt(heights.at(elapsedMs)))
    if (heights.isDone(elapsedMs)) close.end()
    return running
  }
}

internal class LivePageHeight(
  initial: Int,
  private val limit: Int,
  private val toggles: SectionToggles?,
) {
  var current = initial.coerceIn(1, limit)
    private set
  private var remainingResizes = MAX_RESIZE_PASSES
  private var rejectedHeight: Int? = null
  private var lastStep = 0
  private var closing: LiveClose? = null

  fun close(shrinkPx: Int, easing: CssEasing?, close: SectionClose): LiveClose {
    val heights = ClosingHeight(current, (current - shrinkPx).coerceIn(1, limit), easing)
    return LiveClose(close, heights, ::holdAt).also { closing = it }
  }

  private fun holdAt(height: Int): Int {
    current = height.coerceIn(1, limit)
    return current
  }

  fun follow(measured: Int): Boolean {
    val next = measured.coerceIn(1, limit)
    if (closing?.running == true && next > current + ROUNDING_SLACK_PX) return false
    return if (toggles?.moving == true) followSection(next) else followGuarded(next)
  }

  private fun followGuarded(next: Int): Boolean {
    lastStep = 0
    if (next == rejectedHeight) return false
    val resize = next != current && remainingResizes > 0
    if (resize) {
      rejectedHeight = null
      remainingResizes--
      current = next
    } else {
      rejectedHeight = if (next == current) null else next
      remainingResizes = MAX_RESIZE_PASSES
    }
    return resize
  }

  private fun followSection(next: Int): Boolean {
    rejectedHeight = null
    val step = next - current
    val repeatsGrowth = step > 0 && step == lastStep
    val resize = step != 0 && !(repeatsGrowth && remainingResizes == 0)
    if (resize) {
      remainingResizes = if (repeatsGrowth) remainingResizes - 1 else MAX_RESIZE_PASSES - 1
      lastStep = step
      current = next
    }
    return resize
  }
}
