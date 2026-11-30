package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.platform.SoftwareKeyboardController

class HideCountingKeyboard : SoftwareKeyboardController {
  var hides = 0
    private set

  override fun show() = Unit

  override fun hide() {
    hides++
  }
}
