package dev.marzahn.gloriana.ui.rendering.web.live

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.WebView
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving

internal interface LivePageSurface {
  val host: View
  val page: WebView?
  val sizing: LivePageHeight?
  val toggles: SectionToggles?

  fun measurePageNow(): Int

  fun measureWholePageNow(): Int

  fun resizeBeforeTheListFollows(heightPx: Int)

  fun deliverRelease(event: MotionEvent)
}

internal class LiveSectionDriver(private val surface: LivePageSurface) {
  val moving = SectionMoving()
  private var section: LiveSectionMove? = null
  private var heldRelease: HeldRelease? = null
  private val host get() = surface.host

  val shownPx: Int? get() = section?.takeUnless { it.ended }?.shownPx

  fun pressed() {
    heldRelease?.send()
  }

  fun released(tap: SectionTap, event: MotionEvent) {
    val release = HeldRelease(MotionEvent.obtain(event)).also { heldRelease = it }
    if (tap.decided) {
      move(tap, release)
    } else {
      tap.whenDecided { host.post { move(tap, release) } }
      host.postDelayed(release::send, ViewConfiguration.getTapTimeout().toLong())
    }
  }

  private fun move(tap: SectionTap, release: HeldRelease) {
    val bounds = surface.sizing
    if (tap.section == null || bounds == null) return release.send()
    val move = moving.start(bounds.current)
    val easing = surface.toggles?.easing
    val shrinkPx = tap.closingShrinkPx()?.takeUnless { release.sent }
    val close = shrinkPx?.let { bounds.close(surface.measureWholePageNow() - it, easing, move) }
    val section = LiveSectionMove(bounds, move, surface.toggles, close).also { section = it }
    SectionFrames(section).frame()
    pageTogglesTwoFramesBehindACurve(curving = close != null && easing != null) {
      release.send()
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
      val going = section.frame(elapsedMs, surface.measurePageNow(), surface::resizeBeforeTheListFollows)
      section.heightToAwait()?.let { heightPx ->
        host.requestLayout()
        awaitDrawn { section.drawn(heightPx) }
      }
      surface.page?.invalidate()
      if (going) host.postOnAnimation(::frame) else host.requestLayout()
    }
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

  private inner class HeldRelease(private val event: MotionEvent) {
    var sent = false
      private set

    fun send() {
      if (sent) return
      sent = true
      if (heldRelease === this) heldRelease = null
      surface.deliverRelease(event)
      event.recycle()
    }
  }
}
