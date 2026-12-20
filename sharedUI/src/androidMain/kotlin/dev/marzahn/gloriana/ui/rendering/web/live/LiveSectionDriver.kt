package dev.marzahn.gloriana.ui.rendering.web.live

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.WebView
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.rendering.web.document.CssEasing
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration

internal fun View.onHeightAtLeast(heightPx: Int, onReady: () -> Unit): () -> Unit {
  if (height >= heightPx) {
    onReady()
    return {}
  }
  var active = true
  val listener = object : View.OnLayoutChangeListener {
    override fun onLayoutChange(
      v: View, left: Int, top: Int, right: Int, bottom: Int,
      oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int,
    ) {
      if (active && bottom - top >= heightPx) {
        active = false
        v.removeOnLayoutChangeListener(this)
        onReady()
      }
    }
  }
  addOnLayoutChangeListener(listener)
  return {
    if (active) {
      active = false
      removeOnLayoutChangeListener(listener)
    }
  }
}

internal suspend fun View.awaitHeightAtLeast(heightPx: Int, timeout: Duration) {
  if (height >= heightPx) return
  withTimeoutOrNull(timeout) {
    suspendCancellableCoroutine { continuation ->
      val detach = onHeightAtLeast(heightPx) {
        if (continuation.isActive) continuation.resume(Unit)
      }
      continuation.invokeOnCancellation { detach() }
    }
  }
}

internal interface LivePageSurface {
  val host: View
  val page: WebView?
  val sizing: LivePageHeight?
  val toggles: SectionToggles?

  val pageExtentPx: Int?

  fun resizeBeforeTheListFollows(heightPx: Int)

  fun deliverRelease(event: MotionEvent)

  fun freezePicture()

  fun unfreezePicture()
}

internal class LiveSectionDriver(private val surface: LivePageSurface) {
  val moving = SectionMoving()
  var reveal: SectionReveal = SectionReveal.Immediate
  private var section: LiveSectionMove? = null
  private var heldRelease: HeldRelease? = null
  private var cancelLayoutWait: (() -> Unit)? = null
  private val host get() = surface.host

  val shownPx: Int? get() = section?.takeUnless { it.ended }?.shownPx

  fun pressed() {
    heldRelease?.sendNative()
  }

  fun detach() {
    clearLayoutWait()
    heldRelease?.cancel()
    moving.end()
  }

  private sealed interface SectionMoveMode {
    data object Coordinated : SectionMoveMode
    data class Direct(val easing: CssEasing?) : SectionMoveMode
  }

  private fun moveMode(): SectionMoveMode {
    val easing = surface.toggles?.easing
    return if (reveal.coordinated && easing == null) {
      SectionMoveMode.Coordinated
    } else {
      SectionMoveMode.Direct(easing)
    }
  }

  fun released(tap: SectionTap, event: MotionEvent) {
    val release = HeldRelease(tap, MotionEvent.obtain(event)).also { heldRelease = it }
    if (tap.decided) {
      move(tap, release)
    } else {
      tap.whenDecided { host.post { move(tap, release) } }
      if (moveMode() is SectionMoveMode.Direct) {
        host.postDelayed(release::sendNative, ViewConfiguration.getTapTimeout().toLong())
      }
    }
  }

  private fun move(tap: SectionTap, release: HeldRelease) {
    if (release.sent) return
    when (val mode = moveMode()) {
      SectionMoveMode.Coordinated -> moveCoordinated(tap, release)
      is SectionMoveMode.Direct -> moveDirect(tap, release, mode.easing)
    }
  }

  private fun moveCoordinated(tap: SectionTap, release: HeldRelease) {
    if (tap.section != null) {
      release.cancel()
      tap.commitCoordinated()
    } else {
      surface.freezePicture()
      release.sendNative(onNoRetarget = surface::unfreezePicture)
    }
  }

  private fun moveDirect(tap: SectionTap, release: HeldRelease, easing: CssEasing?) {
    val bounds = surface.sizing
    if (tap.section == null || bounds == null) {
      release.sendNative()
      return
    }
    clearLayoutWait()
    val move = moving.start(bounds.current)
    val close = tap.closedPagePx()?.let { bounds.close(it, easing, move) }
    val section = LiveSectionMove(bounds, move, surface.toggles, close).also { section = it }
    SectionFrames(section).frame()
    pageTogglesTwoFramesBehindACurve(curving = close != null && easing != null) {
      release.sendNative()
      awaitDrawn(section::toggleDrawn)
    }
  }

  private fun pageTogglesTwoFramesBehindACurve(curving: Boolean, toggle: () -> Unit) {
    if (curving) host.postOnAnimation { host.postOnAnimation(toggle) } else toggle()
  }

  private inner class SectionFrames(private val section: LiveSectionMove) {
    private val started = SystemClock.uptimeMillis()

    fun frame() {
      val elapsedMs = SystemClock.uptimeMillis() - started
      val going = section.frame(elapsedMs, surface.pageExtentPx, surface::resizeBeforeTheListFollows)
      if (section.ended) {
        clearLayoutWait()
      } else {
        section.heightToAwait()?.let { heightPx ->
          awaitLaidOutAndDrawn(section, heightPx) { section.drawn(heightPx) }
        }
      }
      surface.page?.invalidate()
      if (going) host.postOnAnimation(::frame) else host.requestLayout()
    }
  }

  private fun awaitLaidOutAndDrawn(section: LiveSectionMove, heightPx: Int, onDrawn: () -> Unit) {
    clearLayoutWait()
    val page = surface.page ?: return onDrawn()
    if (page.height >= heightPx) {
      awaitDrawn(onDrawn)
      return
    }
    cancelLayoutWait = page.onHeightAtLeast(heightPx) {
      cancelLayoutWait = null
      if (!section.ended) awaitDrawn(onDrawn)
    }
    host.requestLayout()
  }

  private fun clearLayoutWait() {
    cancelLayoutWait?.invoke()
    cancelLayoutWait = null
  }

  private fun awaitDrawn(onDrawn: () -> Unit) {
    val page = surface.page ?: return onDrawn()
    page.postVisualStateCallback(
      0L,
      object : WebView.VisualStateCallback() {
        override fun onComplete(requestId: Long) = onDrawn()
      },
    )
  }

  private inner class HeldRelease(
    private val tap: SectionTap,
    private val event: MotionEvent,
  ) {
    var sent = false
      private set

    fun sendNative(onNoRetarget: () -> Unit = {}) {
      if (sent) return
      sent = true
      if (heldRelease === this) heldRelease = null
      surface.deliverRelease(event)
      event.recycle()
      tap.commitNative(onNoRetarget)
    }

    fun cancel() {
      if (sent) return
      sent = true
      if (heldRelease === this) heldRelease = null
      val cancelled = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
      surface.deliverRelease(cancelled)
      cancelled.recycle()
      event.recycle()
    }
  }
}
