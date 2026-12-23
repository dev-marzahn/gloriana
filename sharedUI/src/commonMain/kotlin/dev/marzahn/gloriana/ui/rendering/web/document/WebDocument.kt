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

  val Headers: Map<String, String> = mapOf(
    ContentSecurityPolicy.Document.header,
    "X-DNS-Prefetch-Control" to "off",
  )

  val StartScript: String = WEB_START_SCRIPT

  fun build(
    tree: RenderTree,
    headStyle: HeadStyle? = null,
    javaScriptRequested: Boolean = tree.containsScript,
  ): WebPage {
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

private fun wrapDocument(bodyHtml: String, headStyle: HeadStyle?): String {
  val headContent = headStyle?.let { "<style>${it.css}</style>" }.orEmpty()
  return "<!DOCTYPE html><html><head>$headContent</head><body>$bodyHtml</body></html>"
}
