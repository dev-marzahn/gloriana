package dev.marzahn.gloriana.ui.rendering.web.live

import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val MAX_HEIGHT_PX = 12_288
private const val MAX_SURFACE_PIXELS = 16 * 1024 * 1024
private const val MAX_RESIZE_PASSES = 4

internal fun liveHeightLimit(widthPx: Int): Int =
  (MAX_SURFACE_PIXELS / widthPx.coerceAtLeast(1)).coerceIn(1, MAX_HEIGHT_PX)

internal fun liveHeightPx(heightPx: Int, widthPx: Int): Int = heightPx.coerceIn(1, liveHeightLimit(widthPx))

internal class SectionToggles(
  private val window: Duration,
  private val clock: TimeSource = TimeSource.Monotonic,
) {
  @Volatile
  private var last: TimeMark? = null

  fun toggled() {
    last = clock.markNow()
  }

  val moving: Boolean get() = last?.let { it.elapsedNow() < window } == true

  companion object {
    fun of(motion: SectionMotion?, clock: TimeSource = TimeSource.Monotonic): SectionToggles =
      SectionToggles(window = motion?.spatial?.durationMs?.milliseconds ?: Duration.ZERO, clock = clock)
  }
}

internal class LivePageHeight(initial: Int, private val limit: Int, private val toggles: SectionToggles?) {
  var current = initial.coerceIn(1, limit)
    private set
  private var remainingResizes = MAX_RESIZE_PASSES
  private var rejectedHeight: Int? = null
  private var lastStep = 0

  fun follow(measured: Int): Boolean {
    val next = measured.coerceIn(1, limit)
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
