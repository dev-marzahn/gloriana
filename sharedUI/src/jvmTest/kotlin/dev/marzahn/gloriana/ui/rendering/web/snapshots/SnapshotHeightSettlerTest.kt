package dev.marzahn.gloriana.ui.rendering.web.snapshots

import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SnapshotHeightSettlerTest {
  @Test
  fun `scales positive CSS content height by density`() {
    assertEquals(
      360,
      SnapshotHeightSettler.resolveContentHeightPx(contentHeightCss = 180, density = 2f, fallbackHeightPx = 32),
    )
    assertEquals(
      15,
      SnapshotHeightSettler.resolveContentHeightPx(contentHeightCss = 10, density = 1.5f, fallbackHeightPx = 32),
    )
  }

  @Test
  fun `falls back to fallbackHeightPx when page reports zero height`() {
    assertEquals(
      32,
      SnapshotHeightSettler.resolveContentHeightPx(contentHeightCss = 0, density = 2f, fallbackHeightPx = 32),
    )
  }

  @Test
  fun `SnapshotScriptDetector detects script tags and real event handlers only`() {
    val scriptTree = parseTree("<div>hi</div><script>x()</script>")
    val handlerTree = parseTree("<button onclick=\"x()\">Tap</button>")
    val benignOnAttrTree = parseTree("<div one=\"1\" only=\"yes\">Plain</div>")

    assertTrue(SnapshotScriptDetector.containsScript(scriptTree))
    assertTrue(SnapshotScriptDetector.containsScript(handlerTree))
    assertFalse(SnapshotScriptDetector.containsScript(benignOnAttrTree))
  }

  private fun parseTree(html: String): RenderTree =
    assertIs<RenderTreeResult.Parsed>(RenderTree.parseMarkdown(html)).tree
}
