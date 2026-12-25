package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.ui.platform.ViewConfiguration

internal object DefaultTouch : ViewConfiguration {
  override val longPressTimeoutMillis = 500L
  override val doubleTapTimeoutMillis = 300L
  override val doubleTapMinTimeMillis = 40L
  override val touchSlop = 8f
}
