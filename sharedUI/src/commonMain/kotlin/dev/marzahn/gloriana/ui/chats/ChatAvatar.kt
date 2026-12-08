package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.ui.characters.CharacterPicture
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.scaleWithContainer
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_character_deleted
import dev.marzahn.gloriana.ui.resources.ic_person_off
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private const val ICON_SHARE = 0.5f

@Composable
fun ChatAvatar(picture: ChatRowPicture, side: Dp, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val circle = modifier.size(side).clip(GlorianaTheme.shapes.pill)
  when (picture) {
    is ChatRowPicture.Of -> CharacterPicture(
      picture.characterId,
      picture.name,
      picture.avatarPath,
      circle,
      decodeSide = maxOf(side, AvatarSize.List.side),
    )
    ChatRowPicture.CharacterDeleted -> Box(circle.background(colors.surface2), contentAlignment = Alignment.Center) {
      Icon(
        painterResource(Res.drawable.ic_person_off),
        stringResource(Res.string.chat_character_deleted),
        Modifier.scaleWithContainer(side).size(side * ICON_SHARE),
        tint = colors.textMuted,
      )
    }
  }
}
