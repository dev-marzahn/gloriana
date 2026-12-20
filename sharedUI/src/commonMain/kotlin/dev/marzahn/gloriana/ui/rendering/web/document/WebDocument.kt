package dev.marzahn.gloriana.ui.rendering.web.document

import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree

data class WebPage(
  val html: String,
  val remoteImages: AllowedWebImages,
)

object WebDocument {
  const val ASSET_ORIGIN: String = "https://assets.gloriana.invalid"
  const val DOCUMENT_URL: String = "$ASSET_ORIGIN/document.html"
  const val MIME_TYPE: String = "text/html"
  const val ENCODING: String = "utf-8"

  val ContentSecurityPolicy: String =
    "default-src 'none'; " +
      "sandbox allow-scripts; " +
      "script-src 'unsafe-inline'; " +
      "style-src 'unsafe-inline' $ASSET_ORIGIN; " +
      "img-src $ASSET_ORIGIN data:; " +
      "font-src $ASSET_ORIGIN; " +
      "media-src $ASSET_ORIGIN; " +
      "connect-src 'none'; " +
      "frame-src 'none'; " +
      "child-src 'none'; " +
      "object-src 'none'; " +
      "base-uri 'none'; " +
      "form-action 'none'"

  val Headers: Map<String, String> = mapOf(
    "Content-Security-Policy" to ContentSecurityPolicy,
    "X-DNS-Prefetch-Control" to "off",
  )

  val StartScript: String = WEB_START_SCRIPT

  fun build(tree: RenderTree, headStyle: String = "", javaScriptRequested: Boolean = tree.containsScript): WebPage {
    val copy = tree.freshDocument()
    stripForbiddenElements(copy)
    if (!javaScriptRequested) highlightMessage(copy)
    val remoteImages = rewriteRemoteImages(copy, ASSET_ORIGIN)
    return WebPage(
      html = wrapDocument(copy.body().html(), headStyle),
      remoteImages = remoteImages,
    )
  }
}

private fun wrapDocument(bodyHtml: String, headStyle: String): String {
  val headContent = if (headStyle.isEmpty()) "" else "<style>$headStyle</style>"
  return "<!DOCTYPE html><html><head>$headContent</head><body>$bodyHtml</body></html>"
}
