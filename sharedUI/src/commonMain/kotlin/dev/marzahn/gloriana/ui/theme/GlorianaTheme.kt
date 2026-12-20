package dev.marzahn.gloriana.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp

@Immutable
class Look(val tokens: LookTokens, val dark: Boolean, val widthClass: WidthClass, val reducedMotion: Boolean) {
  val set: LookSet = tokens.forMode(dark)
  val shapes = tokens.shapes
  val type = lookType(tokens.fonts, widthClass)
}

internal val LocalLook = staticCompositionLocalOf<Look> { error("No GlorianaTheme above this composable") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlorianaTheme(
  widthClass: WidthClass,
  tokens: LookTokens = rememberDefaultLookTokens(),
  dark: Boolean = isSystemInDarkTheme(),
  reducedMotion: Boolean = rememberReducedMotion(),
  content: @Composable () -> Unit,
) {
  val look = remember(tokens, dark, widthClass, reducedMotion) { Look(tokens, dark, widthClass, reducedMotion) }
  MaterialTheme(
    colorScheme = remember(look.set.colors) { look.set.colors.toColorScheme() },
    motionScheme = look.tokens.motion.scheme,
    typography = look.type.material,
    shapes = look.shapes.material,
  ) {
    CompositionLocalProvider(
      LocalLook provides look,
      LocalContentColor provides look.set.colors.text,
      LocalRippleConfiguration provides null,
      LocalIndication provides GlorianaIndication(look.shapes.control),
      LocalMinimumInteractiveComponentSize provides widthClass.minimumTouchTarget,
      content = content,
    )
  }
}

object GlorianaTheme {
  val colors: LookColors
    @Composable @ReadOnlyComposable get() = LocalLook.current.set.colors

  val fonts: LookFonts
    @Composable @ReadOnlyComposable get() = LocalLook.current.tokens.fonts

  val shapes: LookShapes
    @Composable @ReadOnlyComposable get() = LocalLook.current.shapes

  val shadows: LookShadows
    @Composable @ReadOnlyComposable get() = LocalLook.current.set.shadows

  val type: LookType
    @Composable @ReadOnlyComposable get() = LocalLook.current.type

  val spacing: Spacing
    @Composable @ReadOnlyComposable get() = LocalLook.current.tokens.spacing

  val gutter: Dp
    @Composable @ReadOnlyComposable get() = spacing.gutterFor(widthClass)

  val motion: LookMotion
    @Composable @ReadOnlyComposable get() = LocalLook.current.tokens.motion

  val sizes: LookSizes
    @Composable @ReadOnlyComposable get() = LocalLook.current.tokens.sizes

  val states: LookStates
    @Composable @ReadOnlyComposable get() = LocalLook.current.tokens.states

  val chat: ChatLook
    @Composable @ReadOnlyComposable get() = LocalLook.current.set.chat

  val widthClass: WidthClass
    @Composable @ReadOnlyComposable get() = LocalLook.current.widthClass

  val reducedMotion: Boolean
    @Composable @ReadOnlyComposable get() = LocalLook.current.reducedMotion

  val dark: Boolean
    @Composable @ReadOnlyComposable get() = LocalLook.current.dark
}
