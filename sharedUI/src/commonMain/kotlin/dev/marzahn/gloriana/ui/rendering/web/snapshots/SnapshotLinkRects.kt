package dev.marzahn.gloriana.ui.rendering.web.snapshots

import dev.marzahn.gloriana.ui.rendering.links.MessageLinkUrl

object SnapshotLinkRects {
  private const val LEFT_INDEX = 0
  private const val TOP_INDEX = 1
  private const val RIGHT_INDEX = 2
  private const val BOTTOM_INDEX = 3
  private const val URL_INDEX = 4
  private const val COORD_COUNT = 4
  private const val FIELD_COUNT = 5

  val EXTRACT_LINKS_SCRIPT: String = listOf(
    "(function(){",
    "var out=[];",
    "var sx=window.scrollX||0,sy=window.scrollY||0;",
    "var nodes=document.querySelectorAll('a[href]');",
    "for(var i=0;i<nodes.length;i++){",
    "var a=nodes[i];var href=a.href;if(!href)continue;",
    "var rects=a.getClientRects();",
    "for(var j=0;j<rects.length;j++){",
    "var r=rects[j];",
    "if(r.width>0&&r.height>0){",
    "out.push((r.left+sx)+'\\t'+(r.top+sy)+'\\t'+(r.right+sx)+'\\t'+(r.bottom+sy)+'\\t'+href);",
    "}}}",
    "return out.join('\\n');",
    "})()",
  ).joinToString("")

  fun parseLines(raw: String?, density: Float): List<SnapshotLinkRect> {
    if (raw.isNullOrBlank() || !density.isFinite() || density <= 0f) return emptyList()
    return raw.lineSequence().mapNotNull { line -> parseLine(line, density) }.toList()
  }

  private fun parseLine(line: String, density: Float): SnapshotLinkRect? {
    val parts = line.split('\t', limit = FIELD_COUNT)
    val coords = if (parts.size == FIELD_COUNT) parseCoords(parts, density) else null
    val url = if (coords != null) MessageLinkUrl.parse(parts[URL_INDEX])?.raw else null
    return if (url != null && coords != null) {
      SnapshotLinkRect(url, coords[LEFT_INDEX], coords[TOP_INDEX], coords[RIGHT_INDEX], coords[BOTTOM_INDEX])
    } else {
      null
    }
  }

  private fun parseCoords(parts: List<String>, density: Float): FloatArray? {
    val values = FloatArray(COORD_COUNT)
    for (index in 0 until COORD_COUNT) {
      val scaled = parts[index].toFloatOrNull()?.times(density)
      if (scaled == null || !scaled.isFinite()) return null
      values[index] = scaled
    }
    return values.takeIf { it[RIGHT_INDEX] > it[LEFT_INDEX] && it[BOTTOM_INDEX] > it[TOP_INDEX] }
  }
}
