package dev.marzahn.gloriana.ui.rendering.web.snapshots

import com.fleeksoft.ksoup.Ksoup
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.rendering.web.document.CssColor
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SnapshotDocumentTest {
  private val theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF93405A.toInt())
  private val environment = SnapshotEnvironment(
    theme = theme,
    fontSizeCssPx = 16f,
    density = 2f,
    widthPx = 400,
    loadImages = false,
  )
  private val headStyle = SnapshotDocument.headStyle(environment, textColorArgb = 0xFF1B1B1B.toInt())

  @Test
  fun `the head style carries the theme's dialogue and narration colours after the section rules`() {
    val css = headStyle.css

    assertTrue(":where(.gl-dialogue){color:${CssColor.of(theme.highlights.dialogueArgb)};}" in css)
    assertTrue(":where(.gl-narration){color:${CssColor.of(theme.highlights.narrationArgb)};font-style:italic;}" in css)
    assertTrue(css.indexOf(":where(.gl-dialogue)") > css.indexOf(":where(details)"))
  }

  @Test
  fun `a dark theme asks the browser for its dark colour scheme`() {
    val darkEnvironment = environment.copy(theme = theme.copy(dark = true))

    val css = SnapshotDocument.headStyle(darkEnvironment, textColorArgb = 0xFFF1EBE4.toInt()).css

    assertTrue(":root{color-scheme:dark;}" in css)
  }

  @Test
  fun `a whole-number font size is written without a decimal`() {
    assertTrue("font-size:16px;line-height:1.5;" in headStyle.css)
  }

  @Test
  fun `a built page ships the highlight spans and the stylesheet that colours them`() {
    val tree = assertIs<RenderTreeResult.Parsed>(
      RenderTree.parseHtml(
        """<p>*Outside*</p><details open><summary>"Status"</summary><p>*Mira waits.* "Two crossings."</p></details>""",
      ),
    ).tree

    val page = WebDocument.build(tree, headStyle)
    val document = Ksoup.parse(page.html)

    assertEquals(listOf("Mira waits."), document.select("span.gl-narration").map { it.text() })
    assertEquals(listOf("\"Two crossings.\""), document.select("span.gl-dialogue").map { it.text() })
    assertTrue(".gl-dialogue" in document.head().select("style").first()?.data().orEmpty())
  }
}
