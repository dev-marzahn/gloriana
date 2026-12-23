package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlin.test.Test
import kotlin.test.assertEquals

class ContentSecurityPolicyTest {
  @Test
  fun `the Android document runs its own inline scripts and loads only from the asset origin`() {
    assertEquals(
      policy(sandbox = "sandbox allow-scripts", scripts = "'unsafe-inline'", frames = "'none'"),
      WebDocument.Headers["Content-Security-Policy"],
    )
  }

  @Test
  fun `the Android document with scripts refused runs no script`() {
    assertEquals(
      "Content-Security-Policy" to policy(sandbox = "sandbox allow-scripts", scripts = "'none'", frames = "'none'"),
      AndroidWebViewHardening.ScriptsRefusedPolicy.header,
    )
  }

  @Test
  fun `the desktop document with JavaScript on runs its own inline scripts`() {
    assertEquals(
      policy(sandbox = "sandbox allow-scripts", scripts = "'unsafe-inline'", frames = "'none'"),
      DesktopDocumentPolicy.documentHeaders(allowJavaScript = true)["Content-Security-Policy"],
    )
  }

  @Test
  fun `the desktop document with JavaScript off refuses scripts in the sandbox too`() {
    assertEquals(
      policy(sandbox = "sandbox", scripts = "'none'", frames = "'none'"),
      DesktopDocumentPolicy.documentHeaders(allowJavaScript = false)["Content-Security-Policy"],
    )
  }

  @Test
  fun `the self-probe may open an about frame`() {
    assertEquals(
      policy(sandbox = "sandbox allow-scripts", scripts = "'unsafe-inline'", frames = "about:"),
      AndroidWebViewSelfProbe.ProbeHeaders["Content-Security-Policy"],
    )
  }

  private fun policy(sandbox: String, scripts: String, frames: String): String =
    "default-src 'none'; " +
      "$sandbox; " +
      "script-src $scripts; " +
      "style-src 'unsafe-inline' https://assets.gloriana.invalid; " +
      "img-src https://assets.gloriana.invalid data:; " +
      "font-src https://assets.gloriana.invalid; " +
      "media-src https://assets.gloriana.invalid; " +
      "connect-src 'none'; " +
      "frame-src $frames; " +
      "child-src $frames; " +
      "object-src 'none'; " +
      "base-uri 'none'; " +
      "form-action 'none'"
}
