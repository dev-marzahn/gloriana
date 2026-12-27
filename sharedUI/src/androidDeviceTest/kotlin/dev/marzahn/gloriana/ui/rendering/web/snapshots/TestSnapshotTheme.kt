package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.rendering.web.document.HighlightLook
import dev.marzahn.gloriana.ui.rendering.web.document.SectionLook
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.Highlights
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.LookFonts
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.lookType

private val PhoneWidth = 400.dp
private val TestFonts = LookFonts(
  display = FontFamily.Serif,
  displayCapHeightShare = 0.7f,
  ui = FontFamily.SansSerif,
  mono = FontFamily.Monospace,
)

fun testSnapshotTheme(dark: Boolean, linkColorArgb: Int): SnapshotTheme {
  val colors = if (dark) DarkLookColors else LightLookColors
  return SnapshotTheme(
    dark = dark,
    linkColorArgb = linkColorArgb,
    sections = SectionLook.of(
      colors = colors,
      type = lookType(TestFonts, WidthClass.of(PhoneWidth)),
      density = Density(density = 1f, fontScale = 1f),
    ),
    highlights = HighlightLook.of(
      highlights = Highlights(dialogue = colors.accentText, narration = colors.textMuted),
      surface = colors.raised,
      base = colors.text,
    ),
  )
}
