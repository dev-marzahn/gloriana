package dev.marzahn.gloriana.ui.rendering.pipeline

import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TierClassifierGoldenTest {
  private val cssCommentFixtures: List<String> = checkNotNull(
    javaClass.getResourceAsStream("/rendering/css-comment-fixtures.txt"),
  ).bufferedReader().readLines()
  private fun classifyHtml(html: String): Tier {
    val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html), "Failed to parse: $html")
    return TierClassifier.classify(parsed.tree)
  }

  private fun classifyMarkdown(markdown: String): Tier {
    val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseMarkdown(markdown), "Failed to parse: $markdown")
    return TierClassifier.classify(parsed.tree)
  }

  @Test
  fun `every listed inline element stays in tier 1`() {
    val inlineSnippets = listOf(
      "<b>bold</b>",
      "<strong>strong</strong>",
      "<i>italic</i>",
      "<em>em</em>",
      "<u>underline</u>",
      "<ins>inserted</ins>",
      "<s>strike</s>",
      "<del>deleted</del>",
      "<mark>marked</mark>",
      "<small>small</small>",
      "<sub>sub</sub>",
      "<sup>sup</sup>",
      "<code>code</code>",
      "<q>quote</q>",
      "<cite>cite</cite>",
      "<abbr>abbr</abbr>",
      "<span>span</span>",
      "<font>font</font>",
      "<a href=\"https://example.com\">link</a>",
      "<p>line<br>break</p>",
      "<input type=\"checkbox\" disabled>",
    )

    assertEquals(Tier1Subset.InlineElements.size, inlineSnippets.size)
    val seen = mutableSetOf<String>()
    inlineSnippets.forEach { snippet ->
      val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(snippet), snippet)
      val body = parsed.tree.freshBody()
      body.getAllElements().filter { it !== body }.forEach { seen += it.normalName() }
      assertEquals(Tier.Native, TierClassifier.classify(parsed.tree), snippet)
    }
    assertEquals(Tier1Subset.InlineElements, seen - "p")
  }

  @Test
  fun `every listed block element stays in tier 1`() {
    val blockSnippets = listOf(
      "<p>paragraph</p>",
      "<div>division</div>",
      "<blockquote>quote</blockquote>",
      "<pre>preformatted</pre>",
      "<h1>h1</h1>",
      "<h2>h2</h2>",
      "<h3>h3</h3>",
      "<h4>h4</h4>",
      "<h5>h5</h5>",
      "<h6>h6</h6>",
      "<ul><li>item</li></ul>",
      "<ol><li>item</li></ol>",
      "<hr>",
      "<table><caption>cap</caption><thead><tr><th>H</th></tr></thead>" +
        "<tbody><tr><td>D</td></tr></tbody><tfoot><tr><td>F</td></tr></tfoot></table>",
      "<details><summary>More</summary><p>Inside</p></details>",
      """<img src="https://example.com/a.png" alt="pic">""",
    )

    val seen = mutableSetOf<String>()
    blockSnippets.forEach { snippet ->
      val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(snippet), snippet)
      val body = parsed.tree.freshBody()
      body.getAllElements().filter { it !== body }.forEach { seen += it.normalName() }
      assertEquals(Tier.Native, TierClassifier.classify(parsed.tree), snippet)
    }
    assertEquals(Tier1Subset.BlockElements, seen)
  }

  @Test
  fun `uppercase tags, attributes and css properties stay in tier 1`() {
    val html = """<DIV STYLE="COLOR: RED; PADDING: 4px" ALIGN="CENTER" CLASS="card">hi</DIV>"""
    assertEquals(Tier.Native, classifyHtml(html))
  }

  @Test
  fun `every listed handled attribute on its element stays in tier 1`() {
    val cases = listOf(
      "<span style=\"color: red\">styled</span>",
      "<a href=\"https://example.com\">link</a>",
      """<img src="https://example.com/a.png" alt="a" width="100" height="80">""",
      """<font color="#ff0000" face="serif" size="3">text</font>""",
      "<details open><summary>Title</summary><p>Body</p></details>",
      """<ol start="3" type="a"><li value="4">Item</li></ol>""",
      "<p align=\"center\">p</p>",
      "<div align=\"right\">div</div>",
      """<table><tr><th align="left">h</th><td align="center">d</td></tr></table>""",
    )

    cases.forEach { html ->
      assertEquals(Tier.Native, classifyHtml(html), html)
    }
  }

  @Test
  fun `every listed ignored attribute stays in tier 1 on any allowed element`() {
    val html = """
      <p class="dialogue" id="m1" title="tip" lang="en" dir="ltr" data-speaker="aria" aria-label="speech" role="note">
        <a href="https://example.com" target="_blank" rel="noopener">site</a>
      </p>
    """.trimIndent()
    assertEquals(Tier.Native, classifyHtml(html))
  }

  @Test
  fun `every listed inline css property stays in tier 1 on inline and block elements`() {
    val inlineStyles = listOf(
      "color: #336699",
      "background-color: rgba(10, 20, 30, 0.5)",
      "font-weight: bold",
      "font-style: italic",
      "font-size: 1.2em",
      "font-size: 0.9rem",
      "font-size: 120%",
      "font-size: smaller",
      "font-size: larger",
      "text-decoration: underline",
      "text-align: center",
      cssCommentFixtures[0],
    )

    inlineStyles.forEach { style ->
      assertEquals(Tier.Native, classifyHtml("<span style=\"$style\">x</span>"), "span $style")
      assertEquals(Tier.Native, classifyHtml("<div style=\"$style\">x</div>"), "div $style")
    }
  }

  @Test
  fun `block css properties stay in tier 1 on blocks and send inline elements to tier 2`() {
    val blockStyles = listOf(
      "padding: 8px",
      "margin: 4px 8px",
      "border: 1px solid #888",
      "border-radius: 6px",
    )

    blockStyles.forEach { style ->
      assertEquals(Tier.Native, classifyHtml("<div style=\"$style\">x</div>"), "div $style")
      assertEquals(Tier.Native, classifyHtml("<p style=\"$style\">x</p>"), "p $style")
      assertEquals(Tier.Web, classifyHtml("<span style=\"$style\">x</span>"), "span $style")
    }
  }

  @Test
  fun `unlisted elements, style and script send the message to tier 2`() {
    val tier2Cases = listOf(
      "<style>p { color: red; }</style><p>hi</p>",
      "<script>alert(1)</script><p>hi</p>",
      "<section><p>hi</p></section>",
      "<svg><circle r=\"5\"/></svg>",
      "<iframe src=\"https://example.com\"></iframe>",
      "<canvas></canvas>",
      "<button>click</button>",
      "<input type=\"text\">",
      "<input type=\"checkbox\">",
      "<input>",
      "<custom-card>hello</custom-card>",
    )

    tier2Cases.forEach { html ->
      assertEquals(Tier.Web, classifyHtml(html), html)
    }
  }

  @Test
  fun `event handlers send the message to tier 2`() {
    val cases = listOf(
      "<p onclick=\"alert(1)\">hi</p>",
      """<img src="https://example.com/a.png" onerror="alert(1)">""",
      "<div ONMOUSEOVER=\"x()\">hi</div>",
      """<a href="https://example.com" onfocus="x()">hi</a>""",
    )

    cases.forEach { html ->
      assertEquals(Tier.Web, classifyHtml(html), html)
    }
  }

  @Test
  fun `document root tags and their event handlers send the message to tier 2`() {
    val tier2Cases = listOf(
      "<body onload=\"alert(1)\">hi</body>",
      "<html onclick=\"alert(1)\"><p>hi</p></html>",
      "<p>hi</p><body onload=\"alert(1)\">",
      "<p>hi</p><head onclick=\"alert(1)\">",
      "<frameset onload=\"alert(1)\"></frameset>",
      "<p>hi</p><frameset onload=\"alert(1)\">",
      "<body>hi</body>",
      "<div>\n" + """<3 <body onload="alert(1)">""",
      """<" <body onload="alert(1)">""",
    )

    tier2Cases.forEach { html ->
      assertEquals(Tier.Web, classifyHtml(html), html)
    }

    assertEquals(Tier.Native, classifyMarkdown("`<body onload=\"alert(1)\">`"))
    assertEquals(Tier.Native, classifyHtml("<p title=\"<body onload=1>\">hi</p>"))
    assertEquals(Tier.Native, classifyHtml("<!-- <body onload=\"1\"> --><p>hi</p>"))
    assertEquals(Tier.Native, classifyHtml("<p>1 < 3</p>"))
  }

  @Test
  fun `unlisted attributes and merged table cells send the message to tier 2`() {
    val cases = listOf(
      "<table><tr><td colspan=\"2\">merged</td></tr></table>",
      "<table><tr><th rowspan=\"2\">merged</th></tr></table>",
      "<div href=\"https://example.com\">wrong element</div>",
      "<span align=\"center\">wrong element</span>",
      "<p src=\"https://example.com/a.png\">wrong element</p>",
      "<ul start=\"2\"><li>wrong element</li></ul>",
      "<table border=\"1\"><tr><td>a</td></tr></table>",
      "<span data-=\"empty\">empty data suffix</span>",
      "<span aria-=\"empty\">empty aria suffix</span>",
    )

    cases.forEach { html ->
      assertEquals(Tier.Web, classifyHtml(html), html)
    }
  }

  @Test
  fun `unlisted css properties, absolute font-size and malformed styles send to tier 2`() {
    val cases = listOf(
      "<div style=\"display: flex\">flex</div>",
      "<div style=\"position: absolute\">pos</div>",
      "<div style=\"padding-left: 8px\">longhand</div>",
      "<div style=\"background: red\">shorthand</div>",
      "<div style=\"box-shadow: 0 2px 4px black\">shadow</div>",
      "<div style=\"opacity: 0.5\">opacity</div>",
      "<span style=\"font-size: 16px\">px</span>",
      "<span style=\"font-size: 12pt\">pt</span>",
      "<span style=\"font-size: 2vw\">vw</span>",
      "<span style=\"font-size: calc(1em + 2px)\">calc</span>",
      "<span style=\"color: var(--accent)\">var</span>",
      "<div style=\"background-color: url(https://example.com/a.png)\">url</div>",
      "<span style=\"color\">missing colon</span>",
      cssCommentFixtures[1],
      "<span style=\"color: 'red\">unclosed quote</span>",
    )

    cases.forEach { html ->
      assertEquals(Tier.Web, classifyHtml(html), html)
    }
  }

  @Test
  fun `a listed property with a value the drawing cannot read sends the message to tier 2`() {
    val styles = listOf(
      "margin: 0 auto",
      "margin: -4px",
      "margin: 1px 2px 3px 4px 5px",
      "padding: 5%",
      "border: 1px solid currentColor",
      "border: 1px 2px solid red",
      "border: red",
      "border-radius: 50%",
      "border-radius: 8px 0",
      "color: hsl(120, 50%, 50%)",
      "color: transparent",
      "background-color: nocolour",
      "font-weight: 1000",
      "font-style: oblique 10deg",
      "font-size: 0em",
      "text-align: match-parent",
      "text-decoration: underline wavy red",
      "text-decoration: overline",
      "color: red; margin: 0 auto",
    )

    styles.forEach { style ->
      assertEquals(Tier.Web, classifyHtml("<div style=\"$style\">x</div>"), style)
    }
  }

  @Test
  fun `values that only take a style away stay in tier 1`() {
    val properties = listOf(
      "color",
      "background-color",
      "font-weight",
      "font-style",
      "font-size",
      "text-align",
      "text-decoration",
      "padding",
      "margin",
      "border",
      "border-radius",
    )
    val styles = properties.flatMap { listOf("$it: inherit", "$it: INITIAL", "$it: unset") } +
      listOf("background-color: transparent", "border: none", "border: 0", "border: 0 none", "text-decoration: none")

    styles.forEach { style ->
      assertEquals(Tier.Native, classifyHtml("<div style=\"$style\">x</div>"), style)
    }
  }

  @Test
  fun `typical markdown roleplay message stays in tier 1`() {
    val markdown = """
      *She glances over her shoulder.* "Are you coming?"

      ```kotlin
      val x = 1
      ```

      | Item | Qty |
      | :--- | ---: |
      | Torch | 2 |
    """.trimIndent()
    assertEquals(Tier.Native, classifyMarkdown(markdown))
  }

  @Test
  fun `gfm task list stays in tier 1 with read-only checkbox input`() {
    assertEquals(Tier.Native, classifyMarkdown("- [ ] todo\n- [x] done"))
    assertEquals(Tier.Native, classifyHtml("<input type=\"checkbox\" checked disabled>"))
    assertEquals(Tier.Web, classifyHtml("<input type=\"checkbox\">"))
    assertEquals(Tier.Web, classifyHtml("<input type=\"text\" disabled>"))
  }
}
