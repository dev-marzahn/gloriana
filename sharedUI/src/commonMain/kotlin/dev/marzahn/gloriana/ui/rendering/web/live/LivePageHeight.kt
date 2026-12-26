package dev.marzahn.gloriana.ui.rendering.web.live

import dev.marzahn.gloriana.ui.rendering.web.SectionMove
import dev.marzahn.gloriana.ui.rendering.web.document.CssEasing
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import kotlinx.coroutines.channels.Channel
import kotlin.concurrent.Volatile
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val MAX_HEIGHT_PX = 12_288
private const val MAX_SURFACE_PIXELS = 16 * 1024 * 1024
private const val MAX_RESIZE_PASSES = 4
private const val ROUNDING_SLACK_PX = 1
private val MOVE_SETTLE_ALLOWANCE: Duration = 1.seconds
private val MOVING_PAGE_ALLOWANCE: Duration = 5.seconds

internal object PageExtent {
  const val CSS_PX = """
    (() => {
      const root = document.documentElement;
      const body = document.body;
      const overflow = root.scrollHeight > root.clientHeight ? root.scrollHeight : 0;
      const extent = body.getBoundingClientRect().top + window.scrollY + body.scrollHeight;
      return Math.max(root.getBoundingClientRect().height, extent, overflow);
    })()
  """
  const val READ = "String($CSS_PX)"

  fun cssPx(read: String?): Float? = read?.toFloatOrNull()?.takeIf { it > 0f && it.isFinite() }

  fun devicePx(cssPx: Float, density: Float): Int = ceil(cssPx * density).toInt()

  fun devicePx(read: String?, density: Float): Int? = cssPx(read)?.let { devicePx(it, density) }

  fun wholeCssPx(read: String?): Int? = cssPx(read)?.let { ceil(it).toInt() }
}

internal class PageExtentReads(private val density: Float, private val read: suspend (String) -> String?) {
  private val requests = Channel<Unit>(Channel.CONFLATED)

  fun request() {
    requests.trySend(Unit)
  }

  suspend fun readNow(): Int? = PageExtent.devicePx(read(PageExtent.READ), density)

  suspend fun follow(onChange: (Int) -> Unit) {
    var px: Int? = null
    while (true) {
      val next = readNow()
      if (next != null && next != px) {
        px = next
        onChange(next)
      }
      requests.receive()
    }
  }
}

internal fun liveHeightLimit(widthPx: Int): Int =
  (MAX_SURFACE_PIXELS / widthPx.coerceAtLeast(1)).coerceIn(1, MAX_HEIGHT_PX)

internal fun liveHeightPx(heightPx: Int, widthPx: Int): Int = heightPx.coerceIn(1, liveHeightLimit(widthPx))

internal class MoveDeadlines(private val still: Duration, private val moving: Duration) {
  fun endIfOverdue(move: SectionMove, elapsed: Duration) {
    if (elapsed >= if (move.hasMoved) moving else still) move.end()
  }

  suspend fun endInTime(move: SectionMove, wait: suspend (Duration) -> Unit) {
    var elapsed = Duration.ZERO
    for (deadline in listOf(still, moving)) {
      wait(deadline - elapsed)
      elapsed = deadline
      endIfOverdue(move, elapsed)
    }
  }
}

internal val SectionToggles?.moveDeadlines: MoveDeadlines
  get() {
    val still = (this?.window ?: Duration.ZERO) + MOVE_SETTLE_ALLOWANCE
    return MoveDeadlines(still = still, moving = still + MOVING_PAGE_ALLOWANCE)
  }

internal enum class TogglePhase {
  Idle,
  Moving,
  Settling,
}

internal class SectionToggles(
  val window: Duration,
  private val clock: TimeSource = TimeSource.Monotonic,
  val easing: CssEasing? = null,
) {
  @Volatile
  private var last: TimeMark? = null

  fun toggled() {
    last = clock.markNow()
  }

  val phase: TogglePhase
    get() {
      val elapsed = last?.elapsedNow() ?: return TogglePhase.Idle
      return when {
        elapsed < window -> TogglePhase.Moving
        window > Duration.ZERO && elapsed < window + MOVE_SETTLE_ALLOWANCE -> TogglePhase.Settling
        else -> TogglePhase.Idle
      }
    }

  val moving: Boolean get() = phase == TogglePhase.Moving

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
    return (from + (to - from) * curve.at(elapsedMs.toFloat() / durationMs)).roundToInt().coerceAtLeast(to)
  }

  fun isDone(elapsedMs: Long): Boolean = elapsedMs >= durationMs
}

internal class LiveClose(
  private val move: SectionMove,
  private val heights: ClosingHeight,
  private val holdAt: (Int) -> Unit,
) {
  val openHeightPx: Int get() = move.fromPx
  val holding: Boolean get() = !move.ended
  var curveRunning = true
    private set

  fun step(elapsedMs: Long): Boolean {
    curveRunning = curveRunning && holding
    if (!curveRunning) return false
    holdAt(heights.at(elapsedMs))
    curveRunning = !heights.isDone(elapsedMs)
    return curveRunning
  }
}

private enum class MotionPolicy(
  private val resetOnProgress: Boolean,
  private val feedback: (step: Int, lastStep: Int) -> Boolean,
) {
  Moving(resetOnProgress = true, feedback = { step, lastStep -> step > 0 && step == lastStep }),
  Settling(resetOnProgress = false, feedback = { step, lastStep -> step > 0 || step == lastStep }),
  ;

  fun isFeedback(step: Int, lastStep: Int): Boolean = feedback(step, lastStep)

  fun nextBudget(remaining: Int, feedback: Boolean): Int = when {
    feedback -> remaining - 1
    resetOnProgress -> MAX_RESIZE_PASSES - 1
    else -> remaining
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
  private var inMotion = false
  private var lastMotionStep = 0
  private var closing: LiveClose? = null
  private var pendingSurfaceHeight: Int? = null

  private val heldBy: LiveClose? get() = closing?.takeIf { it.holding }

  val surfaceHeight: Int get() = pendingSurfaceHeight?.let { maxOf(current, it) }
    ?: heldBy?.let { maxOf(current, it.openHeightPx) }
    ?: current

  fun prepareSurface(heightPx: Int) {
    pendingSurfaceHeight = heightPx.coerceIn(1, limit)
  }

  fun snapTo(heightPx: Int) {
    pendingSurfaceHeight = null
    closing = null
    renewResizes()
    current = heightPx.coerceIn(1, limit)
  }

  fun renewResizes() {
    rejectedHeight = null
    leaveMotion()
  }

  fun close(closedPagePx: Int, easing: CssEasing?, move: SectionMove): LiveClose {
    val heights = ClosingHeight(current, closedPagePx.coerceIn(1, current), easing)
    return LiveClose(move, heights, ::holdAt).also { closing = it }
  }

  private fun holdAt(height: Int) {
    current = height.coerceIn(1, limit)
  }

  fun atClosedHeight(measured: Int?): Boolean =
    measured != null && heldBy?.curveRunning == false && measured.coerceIn(1, limit) <= current + ROUNDING_SLACK_PX

  fun follow(measured: Int): Boolean {
    val next = measured.coerceIn(1, limit)
    val held = heldBy != null && !atClosedHeight(next)
    if (held) return false
    return when (toggles?.phase ?: TogglePhase.Idle) {
      TogglePhase.Moving -> followInMotion(next, MotionPolicy.Moving)
      TogglePhase.Settling -> followInMotion(next, MotionPolicy.Settling)
      TogglePhase.Idle -> followAtRest(next)
    }
  }

  private fun followInMotion(next: Int, policy: MotionPolicy): Boolean {
    inMotion = true
    rejectedHeight = null
    val step = next - current
    val feedback = policy.isFeedback(step, lastMotionStep)
    val exhausted = feedback && remainingResizes == 0
    val resize = step != 0 && !exhausted
    if (resize) {
      remainingResizes = policy.nextBudget(remainingResizes, feedback)
      lastMotionStep = step
      current = next
    }
    return resize
  }

  private fun leaveMotion() {
    inMotion = false
    lastMotionStep = 0
    remainingResizes = MAX_RESIZE_PASSES
  }

  private fun followAtRest(next: Int): Boolean {
    if (inMotion) leaveMotion()
    if (next == rejectedHeight) return false
    val exhausted = next != current && remainingResizes == 0
    val resize = next != current && !exhausted
    if (resize) {
      rejectedHeight = null
      remainingResizes--
      current = next
    } else {
      rejectedHeight = if (exhausted) next else null
      remainingResizes = MAX_RESIZE_PASSES
    }
    return resize
  }
}
