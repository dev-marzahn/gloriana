package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.ui.graphics.Color
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock.Paragraph
import dev.marzahn.gloriana.ui.characters.fields.Inline.AsWritten
import dev.marzahn.gloriana.ui.characters.fields.Inline.Styled
import dev.marzahn.gloriana.ui.characters.fields.Inline.Text
import dev.marzahn.gloriana.ui.rendering.tree.MAX_NESTING
import dev.marzahn.gloriana.ui.rendering.tree.MessageMarkdown
import org.intellij.markdown.ast.ASTNode
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val DEEP = 5_000
private const val DEEP_INDENT = 1_500
private const val ONE_MEGABYTE = 1L shl 20
private const val CRASH_LENGTH = 4_096
private const val CRASH_TAIL_START = 4_038
private const val PARSER_BUFFER_BOUNDARY = 2_048
private const val PROPERTY_SEED = 428
private const val RANDOM_CASES = 200
private const val RANDOM_MIN_LENGTH = 8
private const val RICH_MARKUP_UNIT =
  """<div><b>Bold</b> <i>em</i> <span style="color:#f00">red</span> """ +
    """<a href="https://example.com">link</a> <custom>raw</custom> """ +
    "<!-- note --> <script>x<y</script> ![alt](u.png)</div>\n\n"

class WrittenMarkupTest {
  private fun lines(vararg lines: String) = lines.joinToString("\n")

  private fun paragraph(vararg inlines: Inline) = listOf(Paragraph(inlines.toList()))

  private fun bold(vararg inlines: Inline) = Styled(InlineStyle.Bold, inlines.toList())

  private fun table(vararg lines: String) = FieldBlock.AsWritten(lines.joinToString("\n"))

  @Test
  fun `a stray closing tag shows as written`() {
    assertEquals(paragraph(Text("a"), AsWritten("</custom>"), Text("b")), parseFieldMarkup("a</custom>b"))
    assertEquals(paragraph(Text("text"), AsWritten("</aside>")), parseFieldMarkup("text</aside>"))
    assertEquals(
      paragraph(Text("Hello "), AsWritten("</aside>"), Text(" world")),
      parseFieldMarkup("Hello </aside> world"),
    )
    assertEquals(paragraph(bold(Text("x"), AsWritten("</i>"), Text("y"))), parseFieldMarkup("<b>x</i>y</b>"))
    assertEquals(paragraph(Inline.Code("</aside>")), parseFieldMarkup("<code></aside></code>"))
    assertEquals(listOf(FieldBlock.Preformatted("</aside>")), parseFieldMarkup("<pre></aside></pre>"))
  }

  @Test
  fun `a stray list end tag keeps the list together`() {
    val expected = listOf(
      FieldBlock.ItemList(
        ordered = false,
        start = 1,
        items = listOf(
          ListItem(null, paragraph(Text("a"), AsWritten("</ul>"), Text("b"))),
          ListItem(null, paragraph(Text("c"))),
        ),
      ),
    )
    assertEquals(expected, parseFieldMarkup("- a</ul>b\n- c"))
  }

  @Test
  fun `a bare less-than inside a script keeps the script's text`() {
    val script = paragraph(AsWritten("<script>"), Text("if (a<b && c) x()"), AsWritten("</script>"))
    assertEquals(script, parseFieldMarkup("<script>if (a<b && c) x()</script>"))
    assertEquals(
      paragraph(Text("run "), AsWritten("<script>"), Text("if (a<b && c) x()"), AsWritten("</script>")),
      parseFieldMarkup("run <script>if (a<b && c) x()</script>"),
    )
  }

  @Test
  fun `tag and attribute names are read in any case`() {
    assertEquals(paragraph(bold(Text("x")), Text(" y")), parseFieldMarkup("<B>x</b> y"))
    assertEquals(
      paragraph(Inline.Colored(CssColor.Fixed(Color.Red), listOf(Text("red")))),
      parseFieldMarkup("<Font Color=\"red\">red</Font>"),
    )
  }

  @Test
  fun `a GFM alert keeps its marker as text`() {
    listOf("NOTE", "TIP", "IMPORTANT", "WARNING", "CAUTION").forEach { kind ->
      assertEquals(
        listOf(FieldBlock.Quote(listOf(Paragraph(listOf(Text("[!$kind]"))), Paragraph(listOf(Text("body")))))),
        parseFieldMarkup("> [!$kind]\n> body"),
        kind,
      )
    }
  }

  @Test
  fun `raw checkboxes mark their list items and keep their text`() {
    val expected = listOf(
      FieldBlock.ItemList(
        ordered = false,
        start = 1,
        items = listOf(
          ListItem(TaskMark.Done, paragraph(Text("done"))),
          ListItem(TaskMark.Open, paragraph(Text("todo"))),
        ),
      ),
    )
    val html = """<ul><li><input type="checkbox" checked>done</li><li><input type="checkbox">todo</li></ul>"""
    assertEquals(expected, parseFieldMarkup(html))
  }

  @Test
  fun `an unlisted wrapper keeps the blocks inside it`() {
    val expected = listOf(
      FieldBlock.AsWritten("<section>"),
      FieldBlock.Heading(1, listOf(Text("Title"))),
      FieldBlock.ItemList(false, 1, listOf(ListItem(null, paragraph(Text("a"))), ListItem(null, paragraph(Text("b"))))),
      FieldBlock.AsWritten("</section>"),
    )
    assertEquals(expected, parseFieldMarkup(lines("<section>", "", "# Title", "", "- a", "- b", "", "</section>")))
  }

  @Test
  fun `ruby base text keeps its written order`() {
    assertEquals(paragraph(Inline.Ruby("漢字", "k")), parseFieldMarkup("<ruby><rb>漢</rb>字<rt>k</rt></ruby>"))
  }

  @Test
  fun `only the markdown strikethrough strikes, not a look-alike span`() {
    assertEquals(paragraph(Styled(InlineStyle.Strike, listOf(Text("gone")))), parseFieldMarkup("~~gone~~"))
    assertEquals(paragraph(Text("kept")), parseFieldMarkup("<span class=\"user-del\">kept</span>"))
  }

  @Test
  fun `a user's pre can't pass for a table`() {
    assertEquals(listOf(FieldBlock.Preformatted("hi")), parseFieldMarkup("<pre data-as-written>hi</pre>"))
    assertEquals(listOf(FieldBlock.Preformatted("hi")), parseFieldMarkup("<pre data-written-0>hi</pre>"))
  }

  @Test
  fun `a table inside a quote or a list shows without its container markers`() {
    val written = table("| a | b |", "|---|---|", "| 1 | 2 |")
    assertEquals(listOf(FieldBlock.Quote(listOf(written))), parseFieldMarkup("> | a | b |\n> |---|---|\n> | 1 | 2 |"))
    assertEquals(
      listOf(FieldBlock.ItemList(false, 1, listOf(ListItem(null, listOf(written))))),
      parseFieldMarkup("- | a | b |\n  |---|---|\n  | 1 | 2 |"),
    )
  }

  @Test
  fun `cdata, comments and processing instructions show exactly as written`() {
    val cdata = paragraph(Text("a "), AsWritten("<![CDATA[raw]]>"), Text(" b"))
    assertEquals(cdata, parseFieldMarkup("a <![CDATA[raw]]> b"))
    assertEquals(paragraph(AsWritten("<!-- unclosed")), parseFieldMarkup("<!-- unclosed"))
    assertEquals(paragraph(AsWritten("<?php echo 1; ?>")), parseFieldMarkup("<?php echo 1; ?>"))
  }

  @Test
  fun `links open only web and mail addresses`() {
    assertEquals(paragraph(Text("x")), parseFieldMarkup("[x](javascript:alert(1))"))
    assertEquals(paragraph(Text("x")), parseFieldMarkup("<a href=\"javascript:alert(1)\">x</a>"))
    assertEquals(paragraph(Inline.Link("mailto:a@b.c", listOf(Text("m")))), parseFieldMarkup("[m](mailto:a@b.c)"))
  }

  private fun divs(levels: Int) = "<div>".repeat(levels) + "x" + "</div>".repeat(levels)

  private fun quotes(levels: Int) = ">".repeat(levels) + " x"

  private fun nestedQuotes(levels: Int, innermost: List<FieldBlock>): List<FieldBlock> =
    (1..levels).fold(innermost) { inner, _ -> listOf(FieldBlock.Quote(inner)) }

  @Test
  fun `sixty-four levels render and the sixty-fifth shows as written`() {
    assertEquals(paragraph(Text("x")), parseFieldMarkup(divs(MAX_NESTING)))
    assertEquals(paragraph(AsWritten("<div>x</div>")), parseFieldMarkup(divs(MAX_NESTING + 1)))
    assertEquals(nestedQuotes(MAX_NESTING, paragraph(Text("x"))), parseFieldMarkup(quotes(MAX_NESTING)))
    val tooDeep = quotes(MAX_NESTING + 1)
    assertEquals(listOf(FieldBlock.AsWritten(tooDeep)), parseFieldMarkup(tooDeep))
  }

  @Test
  fun `ordinary cards don't trip the nesting limit`() {
    val starts = parseFieldMarkup(lines("<START>", "hi", "", "").repeat(70)).toString()
    assertEquals(70, Regex.escape("AsWritten(text=<START>)").toRegex().findAll(starts).count())
    assertEquals(70, Regex.escape("Text(text=hi)").toRegex().findAll(starts).count())
    val items = "<ul>" + "<li>item".repeat(70) + "</ul>"
    assertEquals(70, (parseFieldMarkup(items).single() as FieldBlock.ItemList).items.size)
    val indented = "```\n" + " ".repeat(140) + "x\n```"
    assertEquals(listOf(FieldBlock.Preformatted(" ".repeat(140) + "x")), parseFieldMarkup(indented))
  }

  @Test
  fun `thousands of levels render as written without crashing`() {
    listOf("- ".repeat(DEEP) + "x", ">".repeat(DEEP) + "x").forEach { deep ->
      assertEquals(listOf(FieldBlock.AsWritten(deep)), parseFieldMarkup(deep))
    }
    listOf("<b>".repeat(DEEP) + "x", divs(DEEP)).forEach { deep ->
      val shown = parseFieldMarkup(deep).toString()
      assertTrue("AsWritten" in shown && "x" in shown, deep.take(10))
    }
  }

  private fun onSmallStack(block: () -> Unit) {
    var failure: Throwable? = null
    val thread = Thread(null, { runCatching(block).onFailure { failure = it } }, "small-stack", ONE_MEGABYTE)
    thread.start()
    thread.join()
    failure?.let { throw it }
  }

  @Test
  fun `deeply indented lists and quotes show as written on a one-megabyte stack`() {
    val indentedList = (0 until DEEP_INDENT).joinToString("\n") { "  ".repeat(it) + "- x" }
    val listAndQuotes = (0 until DEEP_INDENT).joinToString("\n") { "  ".repeat(it) + if (it % 2 == 0) "- x" else "> x" }
    onSmallStack {
      assertEquals(listOf(FieldBlock.AsWritten(indentedList)), parseFieldMarkup(indentedList))
      assertEquals(listOf(FieldBlock.AsWritten(listAndQuotes)), parseFieldMarkup(listAndQuotes))
    }
  }

  @Test
  fun `markers inside a fence are code, not nesting`() {
    listOf(">".repeat(70), "- ".repeat(70) + "x").forEach { line ->
      assertEquals(listOf(FieldBlock.Preformatted(line)), parseFieldMarkup("```\n$line\n```"))
    }
  }

  @Test
  fun `a lifted raw-text element never leaks its placeholder`() {
    val script = "<script>x</script>"
    val shownInText = listOf("\\$script", "| a |\n|---|\n| $script |", "[l](http://a.b/$script)", "<http://a.b/$script>")
    val inAttributes = listOf("<a title=\"$script\">t</a>", "<div title=\"$script\">t</div>")
    (shownInText + inAttributes).forEach { source ->
      val shown = parseFieldMarkup(source).toString()
      assertTrue("data-written" !in shown, "$source -> $shown")
      if (source in shownInText) assertTrue(script in shown, "$source -> $shown")
    }
  }

  @Test
  fun `raw-text elements show their content as written in the source`() {
    listOf("iframe", "noscript", "title", "script").forEach { tag ->
      assertEquals(
        paragraph(Text("a "), AsWritten("<$tag>"), Text("**b** <i>c</i>"), AsWritten("</$tag>"), Text(" d")),
        parseFieldMarkup("a <$tag>**b** <i>c</i></$tag> d"),
        tag,
      )
    }
    assertEquals(paragraph(Inline.Code("<script>x</script>")), parseFieldMarkup("`<script>x</script>`"))
  }

  @Test
  fun `a nested list item keeps the text after it in written order`() {
    val items = (parseFieldMarkup("<ul><li>a<li>b</li>c</li></ul>").single() as FieldBlock.ItemList).items
    assertEquals(listOf(paragraph(Text("a")), paragraph(Text("b")), paragraph(Text("c"))), items.map { it.blocks })
  }

  @Test
  fun `math and highlight markers stay literal`() {
    assertEquals(paragraph(Text("costs \$x\$ or ==hi==")), parseFieldMarkup("costs \$x\$ or ==hi=="))
  }

  @Test
  fun `bare less-than, ampersands and odd brackets stay in the prose`() {
    assertEquals(paragraph(Text("1 < 2 & 3")), parseFieldMarkup("1 < 2 & 3"))
    assertEquals(paragraph(Text("ok "), AsWritten("<sigh>"), Text(" fine")), parseFieldMarkup("ok <sigh> fine"))
    assertEquals(paragraph(Text("<"), AsWritten("<name>"), Text(">")), parseFieldMarkup("<<name>>"))
  }

  @Test
  fun `a written body tag shows as written and keeps its formatted content`() {
    assertEquals(
      paragraph(AsWritten("<body>"), bold(Text("hi")), AsWritten("</body>")),
      parseFieldMarkup("<body><b>hi</b></body>"),
    )
  }

  @Test
  fun `unclosed cdata shows as written without leaking generated tags`() {
    assertEquals(paragraph(AsWritten("<![CDATA[raw")), parseFieldMarkup("<![CDATA[raw"))
    assertEquals(paragraph(Text("a <![CDATA[raw")), parseFieldMarkup("a <![CDATA[raw"))
  }

  @Test
  fun `a closing block tag matched across a blank line stays a real tag`() {
    assertEquals(paragraph(Text("text")), parseFieldMarkup("<div>\n\ntext</div>"))
    assertEquals(paragraph(Text("text")), parseFieldMarkup("<center>\n\ntext</center>"))
    assertEquals(
      listOf(FieldBlock.Details(emptyList(), paragraph(Text("body")))),
      parseFieldMarkup("<details>\n\nbody</details>"),
    )
    assertEquals(
      listOf(Paragraph(listOf(Text("foo"))), Paragraph(listOf(Text("bar"))), Paragraph(listOf(Text("baz")))),
      parseFieldMarkup(lines("<div>", "foo", "", "bar</div> baz")),
    )
    assertEquals(
      listOf(
        FieldBlock.Quote(listOf(Paragraph(listOf(Text("q"))), Paragraph(listOf(Text("r"))))),
        Paragraph(listOf(Text("tail"))),
      ),
      parseFieldMarkup(lines("<blockquote>", "q", "", "r</blockquote> tail")),
    )
  }

  @Test
  fun `the deterministic marker skips collisions already present in the source`() {
    val source = lines("<pre data-written-0>hi</pre>", "", "| a | b |", "|---|---|", "| 1 | 2 |")
    val expected = listOf(FieldBlock.Preformatted("hi"), table("| a | b |", "|---|---|", "| 1 | 2 |"))
    assertEquals(expected, parseFieldMarkup(source))
    assertEquals(expected, parseFieldMarkup(source))
  }

  @Test
  fun `a second checkbox in one list item stays as written`() {
    val html = """<ul><li><input type="checkbox">a <input type="checkbox" checked>b</li></ul>"""
    val expected = listOf(
      FieldBlock.ItemList(
        ordered = false,
        start = 1,
        items = listOf(
          ListItem(
            TaskMark.Open,
            paragraph(Text("a "), AsWritten("<input type=\"checkbox\" checked>"), Text("b")),
          ),
        ),
      ),
    )
    assertEquals(expected, parseFieldMarkup(html))
  }

  @Test
  fun `implicit end tags keep all following siblings in written order`() {
    assertEquals(
      listOf(Paragraph(listOf(Text("one"))), Paragraph(listOf(Text("two")))),
      parseFieldMarkup("<div><p>one<p>two</div>"),
    )
  }

  @Test
  fun `paragraph edge trimming trims only Text, never AsWritten`() {
    assertEquals(listOf(AsWritten("  <tag>  ")), listOf(AsWritten("  <tag>  ")).trimmedText())
    assertEquals(listOf(Text("hi")), listOf(Text("  hi  ")).trimmedText())
  }

  @Test
  fun `parseHtmlTag parses start, end, and self-closing tags without magic indices`() {
    assertEquals(HtmlTag("div", isEnd = false, isSelfClosing = false), parseHtmlTag("<DIV class=\"x\">"))
    assertEquals(HtmlTag("div", isEnd = true, isSelfClosing = false), parseHtmlTag("</div>"))
    assertEquals(HtmlTag("br", isEnd = false, isSelfClosing = true), parseHtmlTag("<br/>"))
    assertEquals(null, parseHtmlTag("not a tag"))
  }

  @Test
  fun `shared tag sets derive from the single structural and inline dispatch enums`() {
    assertTrue(StructuralBlock.entries.all { it.tag in BlockTags && it.tag in ListedTags })
    assertTrue(TaggedInline.entries.all { it.tag in ListedTags })
  }

  @Test
  fun `thousands of split block tags parse linearly`() {
    val count = 3_000
    val source = (1..count).joinToString("\n\n") { "<div>\n\nt$it</div>" }
    val tree = MessageMarkdown.parseTree(source)
    val scanner = BlockEndTagScanner(source)
    val roles = scanner.scan(tree)
    assertEquals(count, roles.values.count { it == BlockEndTagRole.ClosesOuterBlock })
    assertTrue(scanner.visitedNodes <= countAstNodes(tree))
    val blocks = parseFieldMarkup(source)
    assertEquals(count, blocks.size)
    assertEquals(Paragraph(listOf(Text("t1"))), blocks.first())
    assertEquals(Paragraph(listOf(Text("t$count"))), blocks.last())
  }

  @Test
  fun `an end tag nested inside emphasis is not marked as closing an outer block`() {
    val source = "<div>\n\n**</div>**"
    val roles = BlockEndTagScanner(source).scan(MessageMarkdown.parseTree(source))
    assertTrue(roles.values.none { it == BlockEndTagRole.ClosesOuterBlock })
  }

  @Test
  fun `a 4096-character description cut mid-tag at the end parses without throwing`() {
    val tail = "<span style=\"color: red; background: linear-gradient(90deg"
    val lead = "<div><b>Title</b> "
    val filler = "a".repeat(CRASH_TAIL_START - lead.length)
    val source = lead + filler + tail
    assertEquals(CRASH_LENGTH, source.length)
    assertEquals(
      paragraph(bold(Text("Title")), Text(" $filler"), AsWritten(tail)),
      parseFieldMarkup(source),
    )
  }

  @Test
  fun `unclosed tag inside an unclosed element shapes the prefix and keeps the cut tail as written`() {
    assertEquals(
      paragraph(Text("hello "), AsWritten("<span style=\"color: red")),
      parseFieldMarkup("<div>hello <span style=\"color: red"),
    )
  }

  @Test
  fun `unclosed markup tails in any wrapper parse without throwing at short and 4096 lengths`() {
    val tails = listOf(
      "<",
      "</",
      "<div",
      "<div ",
      "<div attr",
      "<div attr=",
      "<div attr=\"val",
      "<div attr='val",
      "<!-- comment",
      "<!-- comment -",
      "<!-- comment --",
      "<![CDATA[raw",
      "<?xml",
      "<!DOCTYPE",
      "<script>unclosed",
      "<style>unclosed",
      "&amp",
      "</div",
      "<span style=\"color: red; background: linear-gradient(90deg",
    )
    for (tail in tails) {
      for (wrapper in listOf("<div>", "<details><summary>Info</summary>", "<p>", "")) {
        val short = wrapper + "<b>x</b> " + tail
        assertTrue(parseFieldMarkup(short).isNotEmpty(), "short: $short")
        val padded = wrapper + "a".repeat((CRASH_LENGTH - wrapper.length - tail.length).coerceAtLeast(0)) + tail
        assertTrue(parseFieldMarkup(padded).isNotEmpty(), "4096: $wrapper + $tail")
      }
    }
  }

  @Test
  fun `every prefix cut of rich markup parses without throwing`() {
    val compact = "x " + RICH_MARKUP_UNIT.trim()
    assertEquals(emptyList(), parseFieldMarkup(compact.substring(0, 0)))
    for (cut in 1..compact.length) {
      val prefix = compact.substring(0, cut)
      assertTrue(parseFieldMarkup(prefix).isNotEmpty(), "cut=$cut")
    }
  }

  @Test
  fun `markup cut across parser buffer and 4096-character boundaries parses without throwing`() {
    val longMarkup = "<div>" + RICH_MARKUP_UNIT.repeat((CRASH_LENGTH / RICH_MARKUP_UNIT.length) + 2)
    val cuts = ((PARSER_BUFFER_BOUNDARY - 32)..(PARSER_BUFFER_BOUNDARY + 32)) +
      ((CRASH_LENGTH - 128)..(CRASH_LENGTH + 16))
    for (cut in cuts) {
      assertTrue(parseFieldMarkup(longMarkup.substring(0, cut)).isNotEmpty(), "cut=$cut")
    }
  }

  @Test
  fun `random truncated markup strings at 4096 and arbitrary lengths parse without throwing`() {
    val fragments = listOf(
      "<div>", "</div>", "<p>", "</p>", "<b>", "</b>", "<span style=\"color: red\">", "</span>",
      "<details><summary>s</summary>", "</details>", "<custom>", "</custom>", "<script>a<b</script>",
      "<style>p{}</style>", "<!-- c -->", "<![CDATA[x]]>", "<?pi?>", "<br>", """<img src="u" alt="a">""",
      "**md**", "`code`", "> quote\n", "- item\n", "plain text ", "&amp; ", "<", ">", "\"", "'",
    )
    val rng = Random(PROPERTY_SEED)
    repeat(RANDOM_CASES) { caseIndex ->
      val targetLen = if (caseIndex % 2 == 0) CRASH_LENGTH else rng.nextInt(RANDOM_MIN_LENGTH, CRASH_LENGTH + 64)
      val built = buildString(targetLen + 32) {
        append(if (rng.nextBoolean()) "<div>x " else "x ")
        while (length < targetLen) append(fragments[rng.nextInt(fragments.size)])
      }.substring(0, targetLen)
      assertTrue(parseFieldMarkup(built).isNotEmpty(), "case=$caseIndex len=$targetLen")
    }
  }

  @Test
  fun `imageMarks keeps every range within the source for cut and unclosed image tags`() {
    val cases = listOf(
      """<img src="https://example.com/a.png" alt="a">""",
      """<div><img src="https://example.com/a.png"><span style="color: red""",
      "<img src=\"https://example.com/a.png\"",
      """<div><img src="https://example.com/a.png" alt="a"""",
    )
    for (source in cases) {
      val marks = imageMarks(source)
      for (mark in marks) {
        assertTrue(mark.range.first >= 0 && mark.range.last < source.length, "out of bounds: $mark in $source")
      }
    }
  }

  private fun countAstNodes(root: ASTNode): Int {
    val stack = ArrayDeque<ASTNode>()
    stack.addLast(root)
    var total = 0
    while (stack.isNotEmpty()) {
      val node = stack.removeLast()
      total++
      node.children.forEach(stack::addLast)
    }
    return total
  }
}
