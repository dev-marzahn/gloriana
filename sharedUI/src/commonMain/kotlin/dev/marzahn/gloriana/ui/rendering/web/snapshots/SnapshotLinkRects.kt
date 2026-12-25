package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.marzahn.gloriana.ui.rendering.blocks.DETAIL_KEY
import dev.marzahn.gloriana.ui.rendering.links.MessageLinkUrl
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class SnapshotTargets(
  val links: List<SnapshotLinkRect> = emptyList(),
  val summaries: List<SummaryRow> = emptyList(),
  val probeLimitReached: Boolean = false,
) {
  fun linkAt(xPx: Float, yPx: Float): String? = links.firstOrNull { it.contains(xPx, yPx) }?.url

  internal fun summaryAt(at: Offset): SummaryRow? = summaries.firstOrNull { at in it.bounds }
}

internal object SnapshotLinkRects {
  val LINK_EVAL_TIMEOUT: Duration = 10.seconds
  private const val FIELD_COUNT = 5

  private const val PROBE_LIMIT = 16_384
  private const val TRUNCATED = "probe-limit"
  private const val HIT_GRID = """
      const boxes = [];
      let budget = $PROBE_LIMIT;
      for (const element of document.querySelectorAll('*')) {
        for (const box of element.getClientRects()) {
          if (box.bottom > 0 && box.top < innerHeight && box.width && box.height) boxes.push(box);
        }
      }
      function measure(node, rect, target) {
        const l = Math.max(0, rect.left), r = Math.min(innerWidth, rect.right);
        const t = Math.max(0, rect.top), b = Math.min(innerHeight, rect.bottom);
        if (l >= r || t >= b) return;
        const xs = new Set([l,r]), ys = new Set([t,b]);
        for (const box of boxes) {
          if (box.right <= l || box.left >= r || box.top >= b || box.bottom <= t) continue;
          xs.add(Math.max(l,box.left)).add(Math.min(r,box.right));
          ys.add(Math.max(t,box.top)).add(Math.min(b,box.bottom));
        }
        const x = Array.from(xs).sort((a,b) => a-b), y = Array.from(ys).sort((a,b) => a-b);
        for (let j=1; j<y.length; j++) {
          let start = null;
          for (let i=1; i<x.length; i++) {
            if (--budget < 0) return false;
            const hit = document.elementFromPoint((x[i-1]+x[i])/2, (y[j-1]+y[j])/2);
            const owns = hit && hit.closest(selector+',button,input,select,textarea') === node;
            if (owns && start === null) start = x[i-1];
            if (start !== null && (!owns || i === x.length-1)) {
              out.push([start,y[j-1],owns ? x[i] : x[i-1],y[j],target].join('\t'));
              start = null;
            }
          }
        }
      }
  """

  val EXTRACT_LINKS_SCRIPT = """
    (() => {
      const selector = 'a[href],details[$DETAIL_KEY]>summary:first-of-type';
      const targets = document.querySelectorAll(selector);
      if (!targets.length) return '';
      const out = [];
      $HIT_GRID
      for (let i=0; i<targets.length; i++) {
        const node = targets[i], d = node.parentElement;
        let parent = node;
        while (parent && getComputedStyle(parent).opacity !== '0') parent = parent.parentElement;
        if (parent || getComputedStyle(node).visibility !== 'visible') continue;
        const summary = node.tagName === 'SUMMARY';
        if (!summary && !/^https?:/i.test(node.href)) continue;
        const target = summary ? (d.open?'open:':'closed:')+i+':'+d.getAttribute('$DETAIL_KEY') : node.href;
        for (const rect of node.getClientRects()) {
          if (measure(node,rect,target) === false) return out.concat('$TRUNCATED').join('\n');
        }
      }
      return out.join('\n');
    })()
  """.trimIndent()

  fun parseLines(raw: String?, density: Float): SnapshotTargets {
    val links = mutableListOf<SnapshotLinkRect>()
    val summaries = mutableListOf<SummaryRow>()
    if (!density.isFinite() || density <= 0f) return SnapshotTargets(links, summaries)
    val truncated = raw == TRUNCATED || raw?.endsWith("\n$TRUNCATED") == true
    for (line in raw.orEmpty().lineSequence()) {
      val fields = line.split('\t', limit = FIELD_COUNT)
      val bounds = parseBounds(fields, density) ?: continue
      val target = fields.last()
      when (val type = target.substringBefore(':')) {
        "open", "closed" -> target.substringAfter(':').substringBefore(':').toIntOrNull()?.let { row ->
          summaries += SummaryRow(target.substringAfterLast(':'), type == "open", bounds, row)
        }
        else -> MessageLinkUrl.parse(target)?.let {
          links += SnapshotLinkRect(it.raw, bounds.left, bounds.top, bounds.right, bounds.bottom)
        }
      }
    }
    return SnapshotTargets(links, summaries, probeLimitReached = truncated)
  }

  private fun parseBounds(fields: List<String>, density: Float): Rect? {
    if (fields.size != FIELD_COUNT) return null
    val coords = fields.iterator()
    fun next() = coords.next().toFloatOrNull()?.times(density) ?: Float.NaN
    return Rect(next(), next(), next(), next()).takeIf {
      it.width.isFinite() && it.height.isFinite() && !it.isEmpty
    }
  }
}
