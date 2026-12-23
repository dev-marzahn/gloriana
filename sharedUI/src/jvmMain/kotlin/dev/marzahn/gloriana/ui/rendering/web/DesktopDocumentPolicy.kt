package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.ui.rendering.web.document.ContentSecurityPolicy
import dev.marzahn.gloriana.ui.rendering.web.document.CspSource
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument

object DesktopDocumentPolicy {
  private const val HEAD_OPEN_TAG: String = "<head>"

  private val JavaScriptOffPolicy: ContentSecurityPolicy =
    ContentSecurityPolicy.Document.copy(sandboxAllowsScripts = false, scriptSrc = CspSource.None)

  fun documentHeaders(allowJavaScript: Boolean): Map<String, String> {
    val policy = if (allowJavaScript) ContentSecurityPolicy.Document else JavaScriptOffPolicy
    return WebAssetResponder.StandardHeaders + policy.header
  }

  fun prepareDocumentHtml(html: String, allowJavaScript: Boolean): String {
    if (!allowJavaScript) return html
    val startScriptTag = "<script>${WebDocument.StartScript}</script>"
    val headIndex = html.indexOf(HEAD_OPEN_TAG, ignoreCase = true)
    return if (headIndex >= 0) {
      val insertAt = headIndex + HEAD_OPEN_TAG.length
      html.substring(0, insertAt) + startScriptTag + html.substring(insertAt)
    } else {
      startScriptTag + html
    }
  }
}
