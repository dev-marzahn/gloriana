package dev.marzahn.gloriana.ui.rendering.web

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopBrowserSessionTest {
  private val fetchScope = CoroutineScope(SupervisorJob())
  private var clientDisposed = false

  @Test
  fun closingBeforeTheBrowserIsOpenedCleansUpAndNeverOpensOne() {
    var browserOpened = false
    val session = DesktopBrowserSession({ clientDisposed = true }, fetchScope) {
      browserOpened = true
      fakeCefBrowser()
    }

    session.close()

    assertFalse(fetchScope.isActive)
    assertTrue(clientDisposed)
    assertFailsWith<IllegalStateException> { session.browser }
    assertFailsWith<IllegalStateException> { session.open() }
    assertFalse(browserOpened)
  }

  @Test
  fun theClientIsDisposedWhenClosingTheBrowserFails() {
    val session = DesktopBrowserSession({ clientDisposed = true }, fetchScope) {
      fakeCefBrowser(onClose = { throw IllegalStateException("close failed") })
    }
    session.open()

    val failure = assertFailsWith<IllegalStateException> { session.close() }

    assertEquals("close failed", failure.message)
    assertFalse(fetchScope.isActive)
    assertTrue(clientDisposed)
  }
}
