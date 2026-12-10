package dev.marzahn.gloriana.ui.rendering.pipeline

object Tier1Subset {
  val InlineElements: Set<String> = setOf(
    "b",
    "strong",
    "i",
    "em",
    "u",
    "ins",
    "s",
    "del",
    "mark",
    "small",
    "sub",
    "sup",
    "code",
    "q",
    "cite",
    "abbr",
    "span",
    "font",
    "a",
    "br",
    "input",
  )

  val BlockElements: Set<String> = setOf(
    "p",
    "div",
    "blockquote",
    "pre",
    "h1",
    "h2",
    "h3",
    "h4",
    "h5",
    "h6",
    "ul",
    "ol",
    "li",
    "hr",
    "table",
    "caption",
    "thead",
    "tbody",
    "tfoot",
    "tr",
    "th",
    "td",
    "details",
    "summary",
    "img",
  )

  val AllowedElements: Set<String> = InlineElements + BlockElements

  val HandledAttributesByElement: Map<String, Set<String>> = mapOf(
    "a" to setOf("href"),
    "img" to setOf("src", "alt", "width", "height"),
    "font" to setOf("color", "face", "size"),
    "details" to setOf("open"),
    "ol" to setOf("start", "type"),
    "li" to setOf("value"),
    "p" to setOf("align"),
    "div" to setOf("align"),
    "td" to setOf("align"),
    "th" to setOf("align"),
    "input" to setOf("type", "checked", "disabled"),
  )

  val IgnoredAttributes: Set<String> = setOf(
    "class",
    "id",
    "title",
    "lang",
    "dir",
    "role",
    "target",
    "rel",
  )

  val InlineCssProperties: Set<String> = setOf(
    "color",
    "background-color",
    "font-weight",
    "font-style",
    "font-size",
    "text-decoration",
    "text-align",
  )

  val BlockOnlyCssProperties: Set<String> = setOf(
    "padding",
    "margin",
    "border",
    "border-radius",
  )

  private const val DATA_PREFIX = "data-"
  private const val ARIA_PREFIX = "aria-"

  fun isIgnoredAttribute(name: String): Boolean =
    name in IgnoredAttributes ||
      (name.startsWith(DATA_PREFIX) && name.length > DATA_PREFIX.length) ||
      (name.startsWith(ARIA_PREFIX) && name.length > ARIA_PREFIX.length)

  fun handledAttributesFor(elementName: String): Set<String> =
    HandledAttributesByElement[elementName].orEmpty()

  fun isAllowedCssProperty(property: String, isBlockElement: Boolean): Boolean =
    property in InlineCssProperties || (isBlockElement && property in BlockOnlyCssProperties)
}
