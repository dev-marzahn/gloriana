package dev.marzahn.gloriana.ui.characters.fields

internal enum class StructuralBlock(val tag: String) {
  Rule("hr"),
  UnorderedList("ul"),
  OrderedList("ol"),
  Quote("blockquote"),
  Preformatted("pre"),
  Details("details"),
}

internal enum class TaggedInline(val tag: String) {
  Code("code"),
  Keyboard("kbd"),
  Quote("q"),
  Font("font"),
  Span("span"),
  Link("a"),
  Ruby("ruby"),
  RubyBase("rb"),
  RubyText("rt"),
  Image("img"),
  LineBreak("br"),
}

internal val HeadingLevels = (1..6).associateBy { "h$it" }
internal val PassThroughBlocks = setOf("p", "div", "center", "li", "summary")
internal val StructuralBlocksByTag = StructuralBlock.entries.associateBy(StructuralBlock::tag)
internal val BlockTags = HeadingLevels.keys + PassThroughBlocks + StructuralBlocksByTag.keys

internal val StyleTags = mapOf(
  "b" to InlineStyle.Bold,
  "strong" to InlineStyle.Bold,
  "i" to InlineStyle.Italic,
  "em" to InlineStyle.Italic,
  "cite" to InlineStyle.Italic,
  "u" to InlineStyle.Underline,
  "ins" to InlineStyle.Underline,
  "s" to InlineStyle.Strike,
  "del" to InlineStyle.Strike,
  "strike" to InlineStyle.Strike,
  "mark" to InlineStyle.Mark,
  "small" to InlineStyle.Small,
  "big" to InlineStyle.Big,
  "sub" to InlineStyle.Subscript,
  "sup" to InlineStyle.Superscript,
)

internal val TaggedInlinesByTag = TaggedInline.entries.associateBy(TaggedInline::tag)
internal val ListedTags = StyleTags.keys + TaggedInlinesByTag.keys + BlockTags
internal val VoidTags = setOf("br", "hr", "img", "input", "wbr", "meta", "link", "source", "area", "col", "embed")
