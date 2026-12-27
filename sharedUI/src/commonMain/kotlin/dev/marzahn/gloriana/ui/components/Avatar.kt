package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.toUpperCase
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.logic.brand.AvatarGradientColors
import dev.marzahn.gloriana.logic.brand.avatarGradientColors
import dev.marzahn.gloriana.ui.navigation.personaMorphShape
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.ic_person_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import kotlin.uuid.Uuid

private const val LETTER_SHARE = 0.4f
private const val OPAQUE = 0xFF shl 24
private val SmallIconMax = 20.dp

private val combiningMarks = setOf(
  CharCategory.NON_SPACING_MARK,
  CharCategory.COMBINING_SPACING_MARK,
  CharCategory.ENCLOSING_MARK,
)

@Immutable
data class AvatarGradient(val start: Color, val end: Color)

fun avatarGradient(seed: Int): AvatarGradient = avatarGradientColors(seed).toAvatarGradient()

fun avatarGradient(id: Uuid): AvatarGradient = avatarGradientColors(id).toAvatarGradient()

internal fun AvatarGradientColors.toAvatarGradient() = AvatarGradient(opaque(startRgb), opaque(endRgb))

private fun opaque(rgb: Int) = Color(OPAQUE or rgb)

fun avatarInitial(name: String, locale: Locale): String? {
  val trimmed = name.trimStart()
  val first = trimmed.firstOrNull()?.takeIf { it.isLetterOrDigit() } ?: return null
  val marks = trimmed.drop(1).takeWhile { it.category in combiningMarks }
  return (first + marks).toUpperCase(locale)
}

internal fun AvatarGradient.brushFromTopStart(direction: LayoutDirection): Brush {
  val topStart = if (direction == LayoutDirection.Ltr) Offset.Zero else Offset(Float.POSITIVE_INFINITY, 0f)
  val bottomEnd = if (direction == LayoutDirection.Ltr) Offset.Infinite else Offset(0f, Float.POSITIVE_INFINITY)
  return Brush.linearGradient(listOf(start, end), topStart, bottomEnd)
}

internal fun Modifier.scaleWithContainer(baseSide: Dp): Modifier = layout { measurable, constraints ->
  val currentSide = minOf(constraints.maxWidth, constraints.maxHeight)
  val basePx = baseSide.roundToPx().coerceAtLeast(1)
  val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
  val scale = currentSide.toFloat() / basePx
  layout(placeable.width, placeable.height) {
    placeable.placeWithLayer(0, 0) {
      scaleX = scale
      scaleY = scale
    }
  }
}

val HasAvatarImage = SemanticsPropertyKey<Unit>("HasAvatarImage")

@Composable
fun Avatar(
  id: Uuid,
  name: String,
  size: AvatarSize,
  modifier: Modifier = Modifier,
  avatarPath: String? = null,
  fullScreenName: String = name,
  onOpenFullScreen: (() -> Unit)? = null,
) {
  val shown = rememberShownImage(id, avatarPath, size.side)
  Box(modifier.size(size.side).avatarFrame(shown, fullScreenName, personaMorphShape(), onOpenFullScreen)) {
    key(id) {
      FadingImage(shown, standIn = { AvatarStandIn(id, name, size.side) }) { bitmap ->
        Image(
          bitmap,
          null,
          Modifier.fillMaxSize().semantics { this[HasAvatarImage] = Unit },
          contentScale = ContentScale.Crop,
        )
      }
    }
  }
}

@Composable
private fun AvatarStandIn(id: Uuid, name: String, side: Dp) {
  val brush = avatarGradient(id).brushFromTopStart(LocalLayoutDirection.current)
  val initial = avatarInitial(name, LocalLocale.current)
  Box(Modifier.fillMaxSize().background(brush), contentAlignment = Alignment.Center) {
    val scaled = Modifier.scaleWithContainer(side)
    if (initial == null) NoNameIcon(side / 2, scaled) else AvatarLetter(initial, side, scaled)
  }
}

@Composable
private fun NoNameIcon(side: Dp, modifier: Modifier = Modifier) {
  val icon = if (side <= SmallIconMax) Res.drawable.ic_person_20 else Res.drawable.ic_person
  Icon(painterResource(icon), null, modifier.size(side), tint = GlorianaTheme.colors.onAvatar)
}

@Composable
internal fun AvatarLetter(initial: String, side: Dp, modifier: Modifier = Modifier) {
  val fonts = GlorianaTheme.fonts
  val letterSide = side * LETTER_SHARE
  val style = TextStyle(fontFamily = fonts.display, fontSize = letterSide.value.sp)
  val croppedToCapitals = modifier.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val capHeight = (letterSide * fonts.displayCapHeightShare).roundToPx()
    layout(placeable.width, capHeight) { placeable.place(0, capHeight - placeable[FirstBaseline]) }
  }
  val withoutFontScale = Density(LocalDensity.current.density, fontScale = 1f)
  CompositionLocalProvider(LocalDensity provides withoutFontScale) {
    Text(initial, croppedToCapitals, style = style, color = GlorianaTheme.colors.onAvatar)
  }
}
