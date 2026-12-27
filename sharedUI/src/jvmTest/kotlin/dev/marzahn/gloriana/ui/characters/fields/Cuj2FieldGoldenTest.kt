package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.ui.graphics.Color
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock.AsWritten
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock.Details
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock.Heading
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock.Image
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock.ItemList
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock.Paragraph
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock.Quote
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock.Rule
import dev.marzahn.gloriana.ui.characters.fields.Inline.Code
import dev.marzahn.gloriana.ui.characters.fields.Inline.Colored
import dev.marzahn.gloriana.ui.characters.fields.Inline.Keyboard
import dev.marzahn.gloriana.ui.characters.fields.Inline.LineBreak
import dev.marzahn.gloriana.ui.characters.fields.Inline.Link
import dev.marzahn.gloriana.ui.characters.fields.Inline.Quoted
import dev.marzahn.gloriana.ui.characters.fields.Inline.Ruby
import dev.marzahn.gloriana.ui.characters.fields.Inline.Styled
import dev.marzahn.gloriana.ui.characters.fields.Inline.Text
import kotlin.test.Test
import kotlin.test.assertEquals

class Cuj2FieldGoldenTest {
  private fun styled(style: InlineStyle, text: String) = Styled(style, listOf(Text(text)))

  @Test
  fun `importer corpus ccv3 png description and creator notes render as before`() {
    val description = "<b>Bold</b> and <mark>marked</mark>.\n# Heading"
    assertEquals(
      listOf(
        Paragraph(
          listOf(
            styled(InlineStyle.Bold, "Bold"),
            Text(" and "),
            styled(InlineStyle.Mark, "marked"),
            Text("."),
          ),
        ),
        Heading(1, listOf(Text("Heading"))),
      ),
      parseFieldMarkup(description),
    )

    val corpusNotes = "<script>fetch('http://stub/x')</script><table><tr><td>prose</td></tr></table> **bold**"
    assertEquals(
      listOf(
        Paragraph(
          listOf(
            Inline.AsWritten("<script>"),
            Text("fetch('http://stub/x')"),
            Inline.AsWritten("</script>"),
            Inline.AsWritten("<table>"),
            Inline.AsWritten("<tr>"),
            Inline.AsWritten("<td>"),
            Text("prose"),
            Inline.AsWritten("</td>"),
            Inline.AsWritten("</tr>"),
            Inline.AsWritten("</table>"),
            Text(" **bold**"),
          ),
        ),
      ),
      parseFieldMarkup(corpusNotes),
    )
  }

  @Test
  fun `importer corpus ccv1, ccv2, ccv3 and charx fields render as before`() {
    assertEquals(
      listOf(Paragraph(listOf(Inline.AsWritten("<START>"), LineBreak, Text("{{char}}: Tea?")))),
      parseFieldMarkup("<START>\n{{char}}: Tea?"),
    )
    assertEquals(
      listOf(Paragraph(listOf(Text("Stay in role. {{original}}")))),
      parseFieldMarkup("Stay in role. {{original}}"),
    )
    assertEquals(
      listOf(Paragraph(listOf(Text("A lighthouse keeper.")))),
      parseFieldMarkup("A lighthouse keeper."),
    )
  }

  @Test
  fun `full cuj 2 ccv3 png creator notes fixture renders every listed form natively`() {
    assertEquals(expectedFullCreatorNotes(), parseFieldMarkup(fullCreatorNotes))
    assertEquals(listOf(Paragraph(listOf(Text("centered")))), parseFieldMarkup("<center>\n\ncentered</center>"))
    assertEquals(
      listOf(Details(emptyList(), listOf(Paragraph(listOf(Text("inside")))))),
      parseFieldMarkup("<details>\n\ninside</details>"),
    )
  }

  private val fullCreatorNotes = """
    # Creator notes
    <b>Bold</b>, <strong>strong</strong>, <i>italic</i>, <em>em</em>, <cite>cite</cite>, <u>under</u>, <ins>ins</ins>, <s>strike</s>, <del>del</del>, <mark>mark</mark>, <small>small</small>, <big>big</big>, H<sub>2</sub>O, x<sup>2</sup>, <code>code</code>, <kbd>Ctrl</kbd>, <q>quoted</q>, <ruby>漢<rt>kan</rt></ruby>.
    <font color="crimson">Crimson</font> and <span style="color: #1a5fb4">blue</span>. <a href="https://example.com">Example</a>.

    **MD bold**, *MD italic*, ~~MD strike~~, `inline code`, [MD link](https://example.org).

    > Quoted note
    ---
    - item one
    - [x] done task
    - [ ] open task

    <details><summary>More info</summary>Hidden detail.</details>
    <script>fetch('http://stub/x')</script> <style>p{color:red}</style> <iframe>frame</iframe>
    <table><tr><td>prose</td></tr></table>
    <custom><b>bold</b> and **md bold**</custom>

    | Col | Val |
    |---|---|
    | A | 1 |

    Footnote[^1]
    <img src="http://stub/a.png" alt="stub"> <img src="data:image/png;base64,AA" alt="inline"> <img src="assets/sky.png" alt="asset"> ![md](http://stub/b.png)
  """.trimIndent()

  private fun expectedFullCreatorNotes(): List<FieldBlock> = listOf(
    Heading(1, listOf(Text("Creator notes"))),
    expectedInlineTagsParagraph(),
    expectedMarkdownParagraph(),
    Quote(listOf(Paragraph(listOf(Text("Quoted note"))))),
    Rule,
    ItemList(
      ordered = false,
      start = 1,
      items = listOf(
        ListItem(null, listOf(Paragraph(listOf(Text("item one"))))),
        ListItem(TaskMark.Done, listOf(Paragraph(listOf(Text("done task"))))),
        ListItem(TaskMark.Open, listOf(Paragraph(listOf(Text("open task"))))),
      ),
    ),
    Details(listOf(Text("More info")), listOf(Paragraph(listOf(Text("Hidden detail."))))),
    expectedUnlistedTagsParagraph(),
    AsWritten("| Col | Val |\n|---|---|\n| A | 1 |"),
    Paragraph(listOf(Text("Footnote[^1]"))),
    Image("http://stub/a.png", "stub"),
    Image("data:image/png;base64,AA", "inline"),
    Image("assets/sky.png", "asset"),
    Image("http://stub/b.png", "md"),
  )

  private fun expectedInlineTagsParagraph() = Paragraph(
    listOf(
      styled(InlineStyle.Bold, "Bold"), Text(", "),
      styled(InlineStyle.Bold, "strong"), Text(", "),
      styled(InlineStyle.Italic, "italic"), Text(", "),
      styled(InlineStyle.Italic, "em"), Text(", "),
      styled(InlineStyle.Italic, "cite"), Text(", "),
      styled(InlineStyle.Underline, "under"), Text(", "),
      styled(InlineStyle.Underline, "ins"), Text(", "),
      styled(InlineStyle.Strike, "strike"), Text(", "),
      styled(InlineStyle.Strike, "del"), Text(", "),
      styled(InlineStyle.Mark, "mark"), Text(", "),
      styled(InlineStyle.Small, "small"), Text(", "),
      styled(InlineStyle.Big, "big"), Text(", H"),
      styled(InlineStyle.Subscript, "2"), Text("O, x"),
      styled(InlineStyle.Superscript, "2"), Text(", "),
      Code("code"), Text(", "),
      Keyboard("Ctrl"), Text(", "),
      Quoted(listOf(Text("quoted"))), Text(", "),
      Ruby("漢", "kan"), Text("."), LineBreak,
      Colored(CssColor.Fixed(Color(0xFFDC143C)), listOf(Text("Crimson"))), Text(" and "),
      Colored(CssColor.Fixed(Color(0xFF1A5FB4)), listOf(Text("blue"))), Text(". "),
      Link("https://example.com", listOf(Text("Example"))), Text("."),
    ),
  )

  private fun expectedMarkdownParagraph() = Paragraph(
    listOf(
      styled(InlineStyle.Bold, "MD bold"), Text(", "),
      styled(InlineStyle.Italic, "MD italic"), Text(", "),
      styled(InlineStyle.Strike, "MD strike"), Text(", "),
      Code("inline code"), Text(", "),
      Link("https://example.org", listOf(Text("MD link"))), Text("."),
    ),
  )

  private fun expectedUnlistedTagsParagraph() = Paragraph(
    listOf(
      Inline.AsWritten("<script>"), Text("fetch('http://stub/x')"), Inline.AsWritten("</script>"),
      Text(" "),
      Inline.AsWritten("<style>"), Text("p{color:red}"), Inline.AsWritten("</style>"),
      Text(" "),
      Inline.AsWritten("<iframe>"), Text("frame"), Inline.AsWritten("</iframe>"),
      LineBreak,
      Inline.AsWritten("<table>"), Inline.AsWritten("<tr>"), Inline.AsWritten("<td>"),
      Text("prose"),
      Inline.AsWritten("</td>"), Inline.AsWritten("</tr>"), Inline.AsWritten("</table>"),
      LineBreak,
      Inline.AsWritten("<custom>"), styled(InlineStyle.Bold, "bold"), Text(" and **md bold**"),
      Inline.AsWritten("</custom>"),
    ),
  )
}
