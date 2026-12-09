package dev.marzahn.gloriana.ui.rendering.web.document

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element

private val ForbiddenElements: Set<String> = setOf(
  "iframe",
  "frame",
  "object",
  "embed",
  "link",
  "meta",
  "base",
)

internal fun stripForbiddenElements(document: Document) {
  document.getAllElements()
    .filter { it.normalName() in ForbiddenElements }
    .forEach(Element::remove)
}
