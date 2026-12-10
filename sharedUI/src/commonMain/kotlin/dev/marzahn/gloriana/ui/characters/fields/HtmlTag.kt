package dev.marzahn.gloriana.ui.characters.fields

internal data class HtmlTag(
  val name: String,
  val isEnd: Boolean,
  val isSelfClosing: Boolean,
)

private val TagPattern = Regex("""<(/?)\s*([a-zA-Z][a-zA-Z0-9-]*)[^>]*?(/?)>""")

internal fun parseHtmlTag(raw: CharSequence): HtmlTag? {
  val (end, name, self) = TagPattern.matchEntire(raw)?.destructured ?: return null
  return HtmlTag(name.lowercase(), isEnd = end.isNotEmpty(), isSelfClosing = self.isNotEmpty())
}

internal fun findHtmlTags(raw: CharSequence): Sequence<HtmlTag> =
  TagPattern.findAll(raw).mapNotNull { parseHtmlTag(it.value) }
