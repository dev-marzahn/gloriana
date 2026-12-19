package dev.marzahn.gloriana.ui.rendering.web.document

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.marzahn.gloriana.ui.rendering.native.resolveTextColor
import dev.marzahn.gloriana.ui.theme.Highlights

data class HighlightLook(val dialogueArgb: Int, val narrationArgb: Int) {
  companion object {
    fun of(highlights: Highlights, surface: Color, base: Color): HighlightLook = HighlightLook(
      dialogueArgb = resolveTextColor(highlights.dialogue, surface, base).toArgb(),
      narrationArgb = resolveTextColor(highlights.narration, surface, base).toArgb(),
    )
  }
}

object HighlightStylesheet {
  fun css(look: HighlightLook): String = buildString {
    append(":where(.").append(NARRATION).append("){color:")
      .append(CssColor.of(look.narrationArgb)).append(";font-style:italic;}")
    append(":where(.").append(DIALOGUE).append("){color:")
      .append(CssColor.of(look.dialogueArgb)).append(";}")
    append(":where(.").append(AUTHORED).append("){color:inherit;}")
  }
}
