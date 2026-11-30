package dev.marzahn.gloriana.ui.navigation

class EscapeKey {
  var isEscapeBack: Boolean = false
    private set

  fun goBack(dispatchBack: () -> Unit) {
    isEscapeBack = true
    try {
      dispatchBack()
    } finally {
      isEscapeBack = false
    }
  }
}
