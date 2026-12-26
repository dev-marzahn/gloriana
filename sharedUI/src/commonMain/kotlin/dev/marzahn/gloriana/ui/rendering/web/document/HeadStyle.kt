package dev.marzahn.gloriana.ui.rendering.web.document

data class HeadStyle(
  val dark: Boolean,
  val textColorArgb: Int,
  val linkColorArgb: Int,
  val fontSizePx: Float,
  val sections: SectionLook,
  val highlights: HighlightLook,
  val sectionMotion: SectionMotion? = null,
) {
  internal val css: String
    get() = buildString {
      append(":root{color-scheme:").append(if (dark) "dark" else "light").append(";}")
      append("html,body{margin:0;padding:0;background:transparent;")
      append("color:").append(CssColor.of(textColorArgb)).append(";")
      append("font-size:").append(CssNumber.tenths(fontSizePx)).append("px;")
      append("line-height:1.5;font-family:sans-serif;overflow-wrap:anywhere;box-sizing:border-box;}")
      append("*,*::before,*::after{box-sizing:inherit;}")
      append("a{color:").append(CssColor.of(linkColorArgb)).append(";}")
      append("img{max-width:100%;height:auto;}")
      append(SectionStylesheet.css(sections))
      append(HighlightStylesheet.css(highlights))
      sectionMotion?.let { append(SectionStylesheet.motionCss(it)) }
    }
}
