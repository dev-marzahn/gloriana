package dev.marzahn.gloriana.android

import android.app.Activity
import android.os.Build
import android.view.ViewGroup

internal fun Activity.letContentFrameTakeTouchModeFocusBeforePie() {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return
  val frame = findViewById<ViewGroup>(android.R.id.content)
  frame.takeFocusBeforeChildren(frame.isInTouchMode)
  frame.viewTreeObserver.addOnTouchModeChangeListener(frame::takeFocusBeforeChildren)
}

private fun ViewGroup.takeFocusBeforeChildren(inTouchMode: Boolean) {
  if (inTouchMode) {
    descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
    isFocusableInTouchMode = true
  } else {
    descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    isFocusable = false
  }
}
