package dev.marzahn.gloriana.ui.theme

import dev.marzahn.elizabeth.ElizabethDark
import dev.marzahn.elizabeth.ElizabethLight
import dev.marzahn.elizabeth.ElizabethScheme
import kotlin.test.Test
import kotlin.test.assertEquals

class MaterialRolesTest {
  @Test
  fun lightSchemeSetsEveryRoleAsTheLookSays() = checkRoles(ElizabethLight, LightLookColors)

  @Test
  fun darkSchemeSetsEveryRoleAsTheLookSays() = checkRoles(ElizabethDark, DarkLookColors)

  private fun checkRoles(tokens: ElizabethScheme, colors: LookColors) = with(colors.toColorScheme()) {
    assertEquals(tokens.accent, primary)
    assertEquals(tokens.accentFg, onPrimary)
    assertEquals(tokens.accentSoft, primaryContainer)
    assertEquals(tokens.accentText, onPrimaryContainer)
    assertEquals(tokens.inverseAccent, inversePrimary)
    assertEquals(tokens.textSubtle, secondary)
    assertEquals(tokens.onNeutral, onSecondary)
    assertEquals(tokens.surface3, secondaryContainer)
    assertEquals(tokens.text, onSecondaryContainer)
    assertEquals(tokens.textMuted, tertiary)
    assertEquals(tokens.onNeutral, onTertiary)
    assertEquals(tokens.surface2, tertiaryContainer)
    assertEquals(tokens.text, onTertiaryContainer)
    assertEquals(tokens.danger, error)
    assertEquals(tokens.onDanger, onError)
    assertEquals(tokens.dangerSoft, errorContainer)
    assertEquals(tokens.dangerText, onErrorContainer)
    assertEquals(tokens.bg, background)
    assertEquals(tokens.text, onBackground)
    assertEquals(tokens.bg, surface)
    assertEquals(tokens.text, onSurface)
    assertEquals(tokens.surface2, surfaceVariant)
    assertEquals(tokens.textMuted, onSurfaceVariant)
    assertEquals(tokens.bg, surfaceTint)
    assertEquals(tokens.inverse, inverseSurface)
    assertEquals(tokens.inverseFg, inverseOnSurface)
    assertEquals(tokens.borderStrong, outline)
    assertEquals(tokens.border, outlineVariant)
    assertEquals(tokens.scrim.copy(alpha = 1f), scrim)
    assertEquals(tokens.scrim, scrim.copy(alpha = colors.scrimAlpha))
    assertEquals(tokens.containerDim, surfaceDim)
    assertEquals(tokens.containerBright, surfaceBright)
    assertEquals(tokens.containerLowest, surfaceContainerLowest)
    assertEquals(tokens.containerLow, surfaceContainerLow)
    assertEquals(tokens.containerMiddle, surfaceContainer)
    assertEquals(tokens.containerHigh, surfaceContainerHigh)
    assertEquals(tokens.containerHighest, surfaceContainerHighest)
    assertEquals(tokens.primaryFixed, primaryFixed)
    assertEquals(tokens.primaryFixedDim, primaryFixedDim)
    assertEquals(tokens.onPrimaryFixed, onPrimaryFixed)
    assertEquals(tokens.onPrimaryFixedVariant, onPrimaryFixedVariant)
    assertEquals(tokens.secondaryFixed, secondaryFixed)
    assertEquals(tokens.secondaryFixedDim, secondaryFixedDim)
    assertEquals(tokens.onSecondaryFixed, onSecondaryFixed)
    assertEquals(tokens.onSecondaryFixedVariant, onSecondaryFixedVariant)
    assertEquals(tokens.tertiaryFixed, tertiaryFixed)
    assertEquals(tokens.tertiaryFixedDim, tertiaryFixedDim)
    assertEquals(tokens.onTertiaryFixed, onTertiaryFixed)
    assertEquals(tokens.onTertiaryFixedVariant, onTertiaryFixedVariant)
  }
}
