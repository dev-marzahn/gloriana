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
  private val css = SnapshotDocument.baseStylesheet(environment, textColorArgb = 0xFF1B1B1B.toInt())

  @Test
  fun `the base stylesheet carries the theme's dialogue and narration colours after the section rules`() {
    assertTrue(":where(.gl-dialogue){color:${CssColor.of(theme.highlights.dialogueArgb)};}" in css)
    assertTrue(":where(.gl-narration){color:${CssColor.of(theme.highlights.narrationArgb)};font-style:italic;}" in css)
    assertTrue(css.indexOf(":where(.gl-dialogue)") > css.indexOf(":where(details)"))
  }

  @Test
  fun `a built page ships the highlight spans and the stylesheet that colours them`() {
    val tree = assertIs<RenderTreeResult.Parsed>(
      RenderTree.parseHtml(
        """<p>*Outside*</p><details open><summary>"Status"</summary><p>*Mira waits.* "Two crossings."</p></details>""",
      ),
    ).tree

    val page = WebDocument.build(tree, css)
    val document = Ksoup.parse(page.html)

    assertEquals(listOf("Mira waits."), document.select("span.gl-narration").map { it.text() })
    assertEquals(listOf("\"Two crossings.\""), document.select("span.gl-dialogue").map { it.text() })
    assertTrue(".gl-dialogue" in document.head().select("style").first()?.data().orEmpty())
  }
}
