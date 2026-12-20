package dev.marzahn.gloriana.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontFamily
import dev.marzahn.gloriana.logic.brand.AvatarGradientTable
import dev.marzahn.gloriana.ui.components.toAvatarGradient
import dev.marzahn.gloriana.ui.testing.GRAPHIC_CONTRAST
import dev.marzahn.gloriana.ui.testing.TEXT_CONTRAST
import dev.marzahn.gloriana.ui.testing.assertContrast
import kotlin.test.Test

class ContrastTest {
  private fun LookColors.textGrounds() = mapOf(
    "canvas" to canvas, "rail" to rail, "pane" to pane, "raised" to raised,
    "surface-2" to surface2, "surface-3" to surface3, "accent-soft" to accentSoft,
  )

  private fun LookColors.texts() = mapOf(
    "text" to text, "text-muted" to textMuted, "text-subtle" to textSubtle,
    "accent-text" to accentText, "danger-text" to dangerText,
  )

  private fun checkMode(mode: String, colors: LookColors) {
    colors.textGrounds().forEach { (ground, background) ->
      colors.texts().forEach { (name, foreground) ->
        assertContrast("$mode $name on $ground", foreground, background, TEXT_CONTRAST)
      }
      assertContrast("$mode accent on $ground", colors.accent, background, GRAPHIC_CONTRAST)
      assertContrast("$mode danger on $ground", colors.danger, background, GRAPHIC_CONTRAST)
    }
    for (fill in listOf(colors.accent, colors.accentHover)) {
      val chip = colors.accentChip.compositeOver(fill)
      assertContrast("$mode chip icon over $fill", colors.accentFg, chip, GRAPHIC_CONTRAST)
    }
    val shade = colors.pictureShade.compositeOver(Color.White)
    assertContrast("$mode picture label", colors.onAvatar, shade, TEXT_CONTRAST)
    assertContrast("$mode secondary", colors.onNeutral, colors.textSubtle, TEXT_CONTRAST)
    assertContrast("$mode tertiary", colors.onNeutral, colors.textMuted, TEXT_CONTRAST)
    with(colors.toColorScheme()) {
      for (fill in listOf(primaryFixed, primaryFixedDim)) {
        assertContrast("$mode primary fixed", onPrimaryFixed, fill, TEXT_CONTRAST)
        assertContrast("$mode primary variant", onPrimaryFixedVariant, fill, TEXT_CONTRAST)
      }
      for (fill in listOf(secondaryFixed, secondaryFixedDim)) {
        assertContrast("$mode secondary fixed", onSecondaryFixed, fill, TEXT_CONTRAST)
        assertContrast("$mode secondary variant", onSecondaryFixedVariant, fill, TEXT_CONTRAST)
      }
      for (fill in listOf(tertiaryFixed, tertiaryFixedDim)) {
        assertContrast("$mode tertiary fixed", onTertiaryFixed, fill, TEXT_CONTRAST)
        assertContrast("$mode tertiary variant", onTertiaryFixedVariant, fill, TEXT_CONTRAST)
      }
    }
    assertContrast("$mode danger-text on danger-soft", colors.dangerText, colors.dangerSoft, TEXT_CONTRAST)
    assertContrast("$mode text-muted on danger-soft", colors.textMuted, colors.dangerSoft, TEXT_CONTRAST)
    assertContrast("$mode accent-fg on accent", colors.accentFg, colors.accent, TEXT_CONTRAST)
    assertContrast("$mode accent-fg on accent-hover", colors.accentFg, colors.accentHover, TEXT_CONTRAST)
    assertContrast(
      "$mode on-accent-container on accent-container",
      colors.onAccentContainer,
      colors.accentContainer,
      TEXT_CONTRAST,
    )
    assertContrast("$mode on-danger on danger", colors.onDanger, colors.danger, TEXT_CONTRAST)
    assertContrast("$mode on-danger on danger-text", colors.onDanger, colors.dangerText, TEXT_CONTRAST)
    assertContrast(
      "$mode on-danger-container on danger-container",
      colors.onDangerContainer,
      colors.dangerContainer,
      TEXT_CONTRAST,
    )
    assertContrast("$mode inverse-fg on inverse", colors.inverseFg, colors.inverse, TEXT_CONTRAST)
    assertContrast("$mode inverse accent on inverse", colors.inverseAccent, colors.inverse, TEXT_CONTRAST)
  }

  @Test
  fun lightPairsReachTheirContrast() = checkMode("light", LightLookColors)

  @Test
  fun darkPairsReachTheirContrast() = checkMode("dark", DarkLookColors)

  @Test
  fun avatarLettersReadOnEveryGradientStopInBothModes() {
    val tokens = defaultLookTokens(LookFonts(FontFamily.Serif, FontFamily.SansSerif, FontFamily.Monospace))
    listOf(tokens.light, tokens.dark).forEach { set ->
      AvatarGradientTable.map { it.toAvatarGradient() }.forEachIndexed { index, gradient ->
        assertContrast("letter on gradient $index start", set.colors.onAvatar, gradient.start, TEXT_CONTRAST)
        assertContrast("letter on gradient $index end", set.colors.onAvatar, gradient.end, TEXT_CONTRAST)
      }
    }
  }
}
