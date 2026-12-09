package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument

object DesktopDocumentPolicy {
  private const val CSP_HEADER: String = "Content-Security-Policy"
  private const val HEAD_OPEN_TAG: String = "<head>"

  private data class CspDirective(val name: String, val value: String) {
    fun render(): String = if (value.isEmpty()) name else "$name $value"
  }

  fun contentSecurityPolicy(allowJavaScript: Boolean): String {
    val origin = WebDocument.ASSET_ORIGIN
    val directives = listOf(
      CspDirective("default-src", "'none'"),
      CspDirective("sandbox", if (allowJavaScript) "allow-scripts" else ""),
      CspDirective("script-src", if (allowJavaScript) "'unsafe-inline'" else "'none'"),
      CspDirective("style-src", "'unsafe-inline' $origin"),
      CspDirective("img-src", "$origin data:"),
      CspDirective("font-src", origin),
      CspDirective("media-src", origin),
      CspDirective("connect-src", "'none'"),
      CspDirective("frame-src", "'none'"),
      CspDirective("child-src", "'none'"),
      CspDirective("object-src", "'none'"),
      CspDirective("base-uri", "'none'"),
      CspDirective("form-action", "'none'"),
    )
    return directives.joinToString("; ") { it.render() }
  }

  fun documentHeaders(allowJavaScript: Boolean): Map<String, String> =
    WebAssetResponder.StandardHeaders + (CSP_HEADER to contentSecurityPolicy(allowJavaScript))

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
