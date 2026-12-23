package dev.marzahn.gloriana.ui.rendering.web.snapshots

import dev.marzahn.gloriana.ui.rendering.web.document.HeadStyle

object SnapshotDocument {
  fun headStyle(environment: SnapshotEnvironment, textColorArgb: Int): HeadStyle = HeadStyle(
    dark = environment.theme.dark,
    textColorArgb = textColorArgb,
    linkColorArgb = environment.theme.linkColorArgb,
    fontSizePx = environment.fontSizeCssPx,
    sections = environment.theme.sections,
    highlights = environment.theme.highlights,
  )
}
