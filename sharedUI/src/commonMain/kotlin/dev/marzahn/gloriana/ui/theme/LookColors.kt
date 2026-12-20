package dev.marzahn.gloriana.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import dev.marzahn.elizabeth.ElizabethDark
import dev.marzahn.elizabeth.ElizabethLight
import dev.marzahn.elizabeth.ElizabethScheme
import dev.marzahn.elizabeth.ElizabethTokens

val DISABLED_ALPHA = ElizabethTokens.disabledAlpha

fun Color.disabled(): Color = copy(alpha = alpha * DISABLED_ALPHA)

fun Color.disabledUnless(enabled: Boolean): Color = if (enabled) this else disabled()

@Immutable
data class LookColors(
  val accent: Color,
  val accentFg: Color,
  val accentHover: Color,
  val accentSoft: Color,
  val accentText: Color,
  val accentRing: Color,
  val accentChip: Color,
  val accentContainer: Color,
  val onAccentContainer: Color,
  val inverseAccent: Color,
  val canvas: Color,
  val rail: Color,
  val pane: Color,
  val raised: Color,
  val surface2: Color,
  val surface3: Color,
  val onNeutral: Color,
  val text: Color,
  val textMuted: Color,
  val textSubtle: Color,
  val borderStrong: Color,
  val border: Color,
  val borderSubtle: Color,
  val successSoft: Color,
  val warningSoft: Color,
  val infoSoft: Color,
  val pausedSoft: Color,
  val danger: Color,
  val onDanger: Color,
  val dangerContainer: Color,
  val onDangerContainer: Color,
  val dangerSoft: Color,
  val dangerText: Color,
  val dangerBorder: Color,
  val inverse: Color,
  val inverseFg: Color,
  val onAvatar: Color,
  val scrim: Color,
  val scrimAlpha: Float,
  val pictureShade: Color,
  val scheme: ElizabethScheme,
)

private fun ElizabethScheme.lookColors() = LookColors(
  accent = accent,
  accentFg = accentFg,
  accentHover = accentHover,
  accentSoft = accentSoft,
  accentText = accentText,
  accentRing = accentRing,
  accentChip = accentChip,
  accentContainer = accentContainer,
  onAccentContainer = onAccentContainer,
  inverseAccent = inverseAccent,
  canvas = bg,
  rail = bgAlt,
  pane = pane,
  raised = surface,
  surface2 = surface2,
  surface3 = surface3,
  onNeutral = onNeutral,
  text = text,
  textMuted = textMuted,
  textSubtle = textSubtle,
  borderStrong = borderStrong,
  border = border,
  borderSubtle = borderSubtle,
  successSoft = successSoft,
  warningSoft = warningSoft,
  infoSoft = infoSoft,
  pausedSoft = pausedSoft,
  danger = danger,
  onDanger = onDanger,
  dangerContainer = dangerContainer,
  onDangerContainer = onDangerContainer,
  dangerSoft = dangerSoft,
  dangerText = dangerText,
  dangerBorder = dangerBorder,
  inverse = inverse,
  inverseFg = inverseFg,
  onAvatar = onAvatar,
  scrim = scrim.copy(alpha = 1f),
  scrimAlpha = scrim.alpha,
  pictureShade = pictureShade,
  scheme = this,
)

val LightLookColors = ElizabethLight.lookColors()
val DarkLookColors = ElizabethDark.lookColors()
