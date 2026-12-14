package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.characters.CharacterMetaRow
import dev.marzahn.gloriana.ui.characters.CharacterPicture
import dev.marzahn.gloriana.ui.characters.fields.FieldContent
import dev.marzahn.gloriana.ui.characters.fields.rememberFieldBlocks
import dev.marzahn.gloriana.ui.chats.StartChatButton
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.ImageLoad
import dev.marzahn.gloriana.ui.components.SheetRest
import dev.marzahn.gloriana.ui.components.opensFullScreenAvatar
import dev.marzahn.gloriana.ui.components.rememberImageFile
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.open
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val PreviewAvatarWidth = 72.dp
private val PreviewAvatarHeight = 96.dp
private val ButtonHeight = 48.dp

data class CharacterPreview(
  val id: Uuid,
  val name: String,
  val creator: String,
  val version: String,
  val description: String,
  val avatarPath: String?,
)

@Composable
fun PreviewSheet(
  preview: CharacterPreview,
  onOpen: () -> Unit,
  onAvatar: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.panel
  GlorianaSheet(onDismiss, modifier, rest = SheetRest.Partial) {
    Column(
      Modifier
        .fillMaxWidth()
        .weight(1f, fill = false)
        .verticalScroll(rememberScrollState()),
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(spacing.s16),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val maxSidePx = with(LocalDensity.current) { maxOf(PreviewAvatarWidth, PreviewAvatarHeight).roundToPx() }
        val hasImage = rememberImageFile(preview.avatarPath, maxSidePx).value is ImageLoad.Ready
        val avatar = Modifier.size(PreviewAvatarWidth, PreviewAvatarHeight).let {
          if (hasImage) it.opensFullScreenAvatar(preview.name, shape, onAvatar) else it.clip(shape)
        }
        CharacterPicture(preview.id, preview.name, preview.avatarPath, avatar)
        Column(Modifier.weight(1f)) {
          Text(preview.name, style = GlorianaTheme.type.material.headlineSmall, color = colors.text)
          CharacterMetaRow(preview.creator, preview.version)
        }
      }
      if (preview.description.isNotBlank()) {
        val blocks = rememberFieldBlocks(preview.description).value.orEmpty()
        FieldContent(blocks, colors.raised, Modifier.padding(top = spacing.s16))
      }
    }
    Row(Modifier.fillMaxWidth().padding(top = spacing.s16), horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
      val tall = Modifier.heightIn(min = ButtonHeight)
      StartChatButton(preview.id, Modifier.weight(1f).then(tall), onChatOpen = onDismiss)
      GlorianaButton(stringResource(Res.string.open), onOpen, tall, icon = Res.drawable.ic_arrow_forward_20)
    }
  }
}
