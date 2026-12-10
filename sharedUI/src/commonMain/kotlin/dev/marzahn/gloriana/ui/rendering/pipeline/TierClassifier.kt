package dev.marzahn.gloriana.ui.rendering.pipeline

import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree

private const val EVENT_HANDLER_PREFIX = "on"
private const val STYLE_ATTRIBUTE = "style"
private const val FONT_SIZE_PROPERTY = "font-size"
private const val INPUT_TAG = "input"
private const val CHECKBOX_TYPE = "checkbox"
private const val MAX_TRACKED_ERRORS = 64
private val DocumentRootTags = setOf("html", "head", "body", "frameset")
private val RootTagError = Regex("""\b(?:html|head|body|frameset)\b""", RegexOption.IGNORE_CASE)

object TierClassifier {
  fun classify(tree: RenderTree): Tier =
    if (hasDocumentRootTag(tree.html) || !allElementsTier1(tree.freshBody())) Tier.Web else Tier.Native
}

private fun allElementsTier1(root: Element): Boolean {
  val stack = ArrayDeque<Element>()
  root.children().forEach { stack.addLast(it) }
  while (stack.isNotEmpty()) {
    val element = stack.removeLast()
    if (!isTier1Element(element)) return false
    element.children().forEach { stack.addLast(it) }
  }
  return true
}

private fun hasDocumentRootTag(html: String): Boolean {
  val parser = Parser.htmlParser().setTrackPosition(true).setTrackErrors(MAX_TRACKED_ERRORS)
  val document = parser.parseInput(html, "")
  val explicitRoot = document.getAllElements().any { element ->
    element.normalName() in DocumentRootTags &&
      (element.attributes().size() > 0 || (element.sourceRange().isTracked() && !element.sourceRange().isImplicit()))
  }
  val droppedRoot = parser.getErrors().any { error ->
    RootTagError.containsMatchIn(error.toString())
  }
  return explicitRoot || droppedRoot
}

private fun isTier1Element(element: Element): Boolean {
  val name = element.normalName()
  val allowed = name in Tier1Subset.AllowedElements && (name != INPUT_TAG || isReadOnlyCheckbox(element))
  if (!allowed) return false
  val isBlock = name in Tier1Subset.BlockElements
  val handled = Tier1Subset.handledAttributesFor(name)
  return element.attributes().all { attribute ->
    isTier1Attribute(attribute.key.lowercase(), attribute.value, handled, isBlock)
  }
}

private fun isReadOnlyCheckbox(element: Element): Boolean =
  element.attr("type").trim().equals(CHECKBOX_TYPE, ignoreCase = true) && element.hasAttr("disabled")

private fun isTier1Attribute(
  key: String,
  value: String,
  handled: Set<String>,
  isBlock: Boolean,
): Boolean = when {
  key.startsWith(EVENT_HANDLER_PREFIX) -> false
  key == STYLE_ATTRIBUTE -> isTier1Style(value, isBlock)
  Tier1Subset.isIgnoredAttribute(key) -> true
  key in handled -> true
  else -> false
}

private fun isTier1Style(style: String, isBlock: Boolean): Boolean {
  val declarations = CssDeclarations.parse(style) ?: return false
  return declarations.all { decl ->
    val propertyAllowed = Tier1Subset.isAllowedCssProperty(decl.property, isBlock)
    val valueAllowed = decl.property != FONT_SIZE_PROPERTY || CssDeclarations.isRelativeFontSize(decl.value)
    propertyAllowed && valueAllowed
  }
}
