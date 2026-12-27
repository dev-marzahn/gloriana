package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.ui.components.AvatarGradient
import dev.marzahn.gloriana.ui.components.FadingImage
import dev.marzahn.gloriana.ui.components.ImageLoad
import dev.marzahn.gloriana.ui.components.avatarFrame
import dev.marzahn.gloriana.ui.components.avatarGradient
import dev.marzahn.gloriana.ui.components.avatarInitial
import dev.marzahn.gloriana.ui.components.brushFromTopStart
import dev.marzahn.gloriana.ui.components.rememberShownImage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import kotlin.uuid.Uuid

private const val LETTER_SHARE = 0.4f
private const val FACES_ALIGNMENT = -1f / 3f
private val TopThird = BiasAlignment(horizontalBias = 0f, verticalBias = FACES_ALIGNMENT)

@Composable
fun CharacterPicture(
  id: Uuid,
  name: String,
  avatarPath: String?,
  modifier: Modifier = Modifier,
  contentScale: ContentScale = ContentScale.Crop,
  decodeSide: Dp? = null,
) {
  if (decodeSide != null) {
    Box(modifier) {
      ShownCharacterPicture(id, name, rememberShownImage(id, avatarPath, decodeSide), contentScale)
    }
  } else {
    BoxWithConstraints(modifier) {
      val shown = rememberShownImage(id, avatarPath, maxOf(maxWidth, maxHeight))
      ShownCharacterPicture(id, name, shown, contentScale)
    }
  }
}

@Composable
internal fun FullScreenCharacterPicture(
  id: Uuid,
  name: String,
  avatarPath: String?,
  size: DpSize,
  onOpenFullScreen: () -> Unit,
) {
  val shown = rememberShownImage(id, avatarPath, maxOf(size.width, size.height))
  Box(Modifier.size(size).avatarFrame(shown, name, GlorianaTheme.shapes.panel, onOpenFullScreen)) {
    ShownCharacterPicture(id, name, shown, ContentScale.Crop)
  }
}

@Composable
private fun ShownCharacterPicture(id: Uuid, name: String, shown: ImageLoad, contentScale: ContentScale) {
  key(id) {
    FadingImage(shown, standIn = { LetterPicture(id, name, Modifier.fillMaxSize()) }) { bitmap ->
      Image(bitmap, null, Modifier.fillMaxSize(), alignment = TopThird, contentScale = contentScale)
    }
  }
}

@Composable
fun LetterPicture(id: Uuid, name: String, modifier: Modifier = Modifier) {
  LetterPicture(avatarGradient(id), name, modifier)
}

@Composable
fun LetterPicture(gradient: AvatarGradient, name: String, modifier: Modifier = Modifier) {
  val brush = gradient.brushFromTopStart(LocalLayoutDirection.current)
  BoxWithConstraints(modifier.background(brush)) {
    val side = maxWidth * LETTER_SHARE
    val initial = avatarInitial(name, LocalLocale.current)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      if (initial == null) {
        Icon(painterResource(Res.drawable.ic_person), null, tint = GlorianaTheme.colors.onAvatar)
      } else {
        val letterSize = side.value.sp
        val style = TextStyle(fontFamily = GlorianaTheme.fonts.display, fontSize = letterSize, lineHeight = letterSize)
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
          Text(initial, style = style, color = GlorianaTheme.colors.onAvatar)
        }
      }
    }
  }
}

