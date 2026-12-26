package dev.marzahn.gloriana.ui.rendering.web.snapshots

import com.fleeksoft.ksoup.Ksoup
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.rendering.web.document.CssEasing
import dev.marzahn.gloriana.ui.rendering.web.document.CssType
import dev.marzahn.gloriana.ui.rendering.web.document.HighlightLook
import dev.marzahn.gloriana.ui.rendering.web.document.SectionLook
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val TEXT_COLOR_ARGB = 0xFF1B1B1B.toInt()

class SnapshotHeadStyleTest {
  private val environment = SnapshotEnvironment(
    theme = SnapshotTheme(
      dark = false,
      linkColorArgb = 0xFF93405A.toInt(),
      sections = SectionLook(
        surfaceArgb = 0xFFF1EBE4.toInt(),
        hoverArgb = 0xFFE8E0D7.toInt(),
        mutedArgb = 0x99574E47.toInt(),
        summary = CssType(sizePx = 15f, linePx = 24f),
        detail = CssType(sizePx = 16.1f, linePx = 25.3f),
      ),
      highlights = HighlightLook(dialogueArgb = 0xFF9E1F58.toInt(), narrationArgb = 0xFF5A524C.toInt()),
    ),
    fontSizeCssPx = 16.5f,
    density = 2f,
    widthPx = 400,
    loadImages = false,
  )
  private val motion = SectionMotion(
    spatial = CssEasing(durationMs = 500, stops = listOf(0f, 1.05f, 1f)),
    effects = CssEasing(durationMs = 150, stops = listOf(0f, 1f)),
  )
  private val variant = SnapshotVariant(
    SnapshotKey("hash", TEXT_COLOR_ARGB),
    emptyMap(),
    assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml("<p>Hello</p>")).tree,
    SnapshotDocument.headStyle(environment, TEXT_COLOR_ARGB),
  )
  private val snapshotRules = expectedRules("snapshot.css")
  private val motionRules = expectedRules("section-motion.css")

  @Test
  fun `a snapshot's head carries exactly the page, section and highlight rules`() = runTest {
    assertEquals(snapshotRules, oneRulePerLine(variant.page()))
  }

  @Test
  fun `a live page's head carries the snapshot's rules and then the section motion`() = runTest {
    assertEquals(snapshotRules + motionRules, oneRulePerLine(variant.livePage(motion)))
  }

  private fun oneRulePerLine(page: WebPage): String =
    Ksoup.parse(page.html).head().select("style").single().data().replace("}", "}\n")

  private fun expectedRules(fileName: String): String =
    checkNotNull(javaClass.getResourceAsStream("/rendering/head-style/$fileName")) { "Missing $fileName" }
      .bufferedReader().use { it.readText() }
}
