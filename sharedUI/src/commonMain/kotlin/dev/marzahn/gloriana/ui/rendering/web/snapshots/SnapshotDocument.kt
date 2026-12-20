package dev.marzahn.gloriana.ui.rendering.web.snapshots

import dev.marzahn.gloriana.ui.rendering.web.document.CssColor
import dev.marzahn.gloriana.ui.rendering.web.document.CssNumber
import dev.marzahn.gloriana.ui.rendering.web.document.HighlightStylesheet
import dev.marzahn.gloriana.ui.rendering.web.document.SectionStylesheet

object SnapshotDocument {
  fun baseStylesheet(environment: SnapshotEnvironment, textColorArgb: Int): String {
    val scheme = if (environment.theme.dark) "dark" else "light"
    val textColor = CssColor.of(textColorArgb)
    val linkColor = CssColor.of(environment.theme.linkColorArgb)
    val fontSize = CssNumber.tenths(environment.fontSizeCssPx)
    return buildString {
      append(":root{color-scheme:").append(scheme).append(";}")
      append("html,body{margin:0;padding:0;background:transparent;")
      append("color:").append(textColor).append(";")
      append("font-size:").append(fontSize).append("px;")
      append("line-height:1.5;font-family:sans-serif;overflow-wrap:anywhere;box-sizing:border-box;}")
      append("*,*::before,*::after{box-sizing:inherit;}")
      append("a{color:").append(linkColor).append(";}")
      append("img{max-width:100%;height:auto;}")
      append(SectionStylesheet.css(environment.theme.sections))
      append(HighlightStylesheet.css(environment.theme.highlights))
    }
  }
}
