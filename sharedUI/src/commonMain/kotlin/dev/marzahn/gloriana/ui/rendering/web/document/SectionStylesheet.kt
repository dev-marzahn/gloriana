package dev.marzahn.gloriana.ui.rendering.web.document

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.LookType

data class CssType(val sizePx: Float, val linePx: Float) {
  companion object {
    fun of(style: TextStyle, density: Density): CssType = with(density) {
      CssType(sizePx = style.fontSize.toDp().value, linePx = style.lineHeight.toDp().value)
    }
  }
}

data class SectionLook(
  val surfaceArgb: Int,
  val hoverArgb: Int,
  val mutedArgb: Int,
  val summary: CssType,
  val detail: CssType,
) {
  companion object {
    fun of(colors: LookColors, type: LookType, density: Density): SectionLook = SectionLook(
      surfaceArgb = colors.surface2.toArgb(),
      hoverArgb = colors.surface3.toArgb(),
      mutedArgb = colors.textMuted.toArgb(),
      summary = CssType.of(type.message, density),
      detail = CssType.of(type.readingSmall, density),
    )
  }
}

enum class WebFont(val fileName: String, val weight: Int, val italic: Boolean) {
  LiterataRegular("literata_regular.ttf", weight = 400, italic = false),
  LiterataItalic("literata_italic.ttf", weight = 400, italic = true),
  LiterataBold("literata_bold.ttf", weight = 700, italic = false),
  LiterataBoldItalic("literata_bold_italic.ttf", weight = 700, italic = true),
  ;

  val url: String get() = "${WebDocument.ASSET_ORIGIN}/fonts/$fileName"
  val resourcePath: String get() = "font/$fileName"

  companion object {
    const val MIME_TYPE: String = "font/ttf"
    const val FAMILY: String = "Literata"

    fun atUrl(url: String): WebFont? = entries.firstOrNull { it.url == url }
  }
}

private const val EN_SPACE = ' '
private const val CHEVRON_RIGHT_PATH = "M504-480 320-664l56-56 240 240-240 240-56-56 184-184Z"
private const val EXPAND_MORE_PATH = "M480-345 240-585l56-56 184 184 184-184 56 56-240 240Z"

private fun iconMask(path: String): String =
  "url(\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 -960 960 960'%3E" +
    "%3Cpath d='$path'/%3E%3C/svg%3E\")"

object SectionStylesheet {
  private const val SUMMARY = ":where(summary)"
  private const val OPEN_SUMMARY = ":where(details[open] > summary)"
  private const val CLOSED_LAYER = "::before"
  private const val OPEN_LAYER = "::after"
  private const val CHEVRON_LAYERS = "$SUMMARY$CLOSED_LAYER,$SUMMARY$OPEN_LAYER"

  fun css(look: SectionLook): String = buildString {
    WebFont.entries.forEach { font ->
      append("@font-face{font-family:").append(WebFont.FAMILY)
      append(";src:url(\"").append(font.url).append("""") format("truetype")""")
      append(";font-weight:").append(font.weight)
      append(";font-style:").append(if (font.italic) "italic" else "normal")
      append(";font-display:block;}")
    }
    val family = "${WebFont.FAMILY},serif"
    val muted = CssColor.of(look.mutedArgb)
    append(":where(details){display:block;background:").append(CssColor.of(look.surfaceArgb))
    append(";border-radius:10px;padding:0 12px;margin:8px 0;overflow-wrap:anywhere;font-family:").append(family)
    appendType(look.detail).append("}")
    append(":where(details[open]){padding-bottom:12px;}")
    append(":where(summary){position:relative;display:block;box-sizing:border-box;min-height:48px;")
    append("margin:0 -12px;padding:12px;padding-inline-end:40px;font-family:").append(family)
    appendType(look.summary)
    append("cursor:pointer;list-style:none;border-radius:10px;-webkit-tap-highlight-color:transparent;}")
    val pressedFill = "{background:${CssColor.of(look.hoverArgb)};}"
    append(":where(summary:active,summary:focus-visible)").append(pressedFill)
    append("@media (hover:hover){:where(summary:hover)").append(pressedFill).append("}")
    append(":where(summary)::-webkit-details-marker{display:none;}")
    append("$CHEVRON_LAYERS{content:\"\";position:absolute;width:20px;height:20px;")
    append("inset-inline-end:12px;top:50%;transform:translateY(-50%);background:").append(muted).append(";}")
    append("$SUMMARY$CLOSED_LAYER{").appendMask(CHEVRON_RIGHT_PATH).append("}")
    append("$SUMMARY$OPEN_LAYER{opacity:0;").appendMask(EXPAND_MORE_PATH).append("}")
    append("$OPEN_SUMMARY$CLOSED_LAYER{opacity:0;}")
    append("$OPEN_SUMMARY$OPEN_LAYER{opacity:1;}")
    append(":where(details :is(p,ul,ol,li)){margin:0;padding:0;}")
    append(":where(details :is(p,ul,ol) + :is(p,ul,ol)){margin-top:8px;}")
    append(":where(details li + li){margin-top:4px;}")
    append(":where(details :is(ul,ol)){padding-inline-start:18px;list-style-position:outside;}")
    append(":where(details ul){list-style-type:\"•$EN_SPACE\";}")
    append(":where(details ol){list-style-type:decimal;}")
    append(":where(details li)::marker{color:").append(muted).append(";}")
  }

  fun motionCss(motion: SectionMotion): String = buildString {
    val spatial = motion.spatial.css
    val effects = motion.effects.css
    append(":where(details){interpolate-size:allow-keywords;transition:padding-bottom ").append(spatial).append(";}")
    val fadeOutAfterShrinkMs = (motion.spatial.durationMs - motion.effects.durationMs).coerceAtLeast(0)
    append(":where(details)::details-content{block-size:0;overflow:clip;opacity:0;transition:block-size ")
    append(spatial).append(",opacity ").append(effects).append(' ').append(fadeOutAfterShrinkMs).append("ms")
    append(",content-visibility ").append(spatial).append(" allow-discrete;}")
    append(":where(details[open])::details-content{block-size:auto;opacity:1;transition-delay:0s;}")
    append("$CHEVRON_LAYERS{transition:opacity ").append(effects).append(";}")
  }

  private fun StringBuilder.appendType(type: CssType): StringBuilder =
    append(";font-size:").append(CssNumber.tenths(type.sizePx))
      .append("px;line-height:").append(CssNumber.tenths(type.linePx)).append("px;")

  private fun StringBuilder.appendMask(path: String): StringBuilder {
    val mask = iconMask(path)
    return append("-webkit-mask:").append(mask).append(" center/20px no-repeat;")
      .append("mask:").append(mask).append(" center/20px no-repeat;")
  }
}
