package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.CharacterAsset
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.FieldNote
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.KeptInViewWhileFocused
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.PanelRow
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.files.rememberFilePicker
import dev.marzahn.gloriana.ui.lorebooks.attach.CardLorebookField
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.asset_kind
import dev.marzahn.gloriana.ui.resources.avatar_cant_open
import dev.marzahn.gloriana.ui.resources.avatar_hint
import dev.marzahn.gloriana.ui.resources.avatar_not_image
import dev.marzahn.gloriana.ui.resources.avatar_storage
import dev.marzahn.gloriana.ui.resources.choose_image
import dev.marzahn.gloriana.ui.resources.field_assets
import dev.marzahn.gloriana.ui.resources.field_avatar
import dev.marzahn.gloriana.ui.resources.field_creator
import dev.marzahn.gloriana.ui.resources.field_creator_notes
import dev.marzahn.gloriana.ui.resources.field_tags
import dev.marzahn.gloriana.ui.resources.field_tags_unreadable
import dev.marzahn.gloriana.ui.resources.field_tags_unreadable_detail
import dev.marzahn.gloriana.ui.resources.field_version
import dev.marzahn.gloriana.ui.resources.ic_draft
import dev.marzahn.gloriana.ui.resources.ic_image
import dev.marzahn.gloriana.ui.resources.remove
import dev.marzahn.gloriana.ui.resources.tags_hint
import dev.marzahn.gloriana.ui.resources.tags_placeholder
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val AssetTileSize = 40.dp
private val AvatarPreview = 56.dp
private val ImageKinds = setOf("icon", "background", "emotion", "user_icon", "image")
private val AvatarFiles = FileChoice.images(several = false)

internal fun privateRows(input: PanelInput): List<PanelRow> = listOfNotNull(
  { AvatarRow(input) },
  { ShortTextRow(input, CharacterText.Creator, Res.string.field_creator) },
  { ShortTextRow(input, CharacterText.Version, Res.string.field_version) },
  { LongTextRow(input, CharacterText.CreatorNotes, Res.string.field_creator_notes) },
  { TagsRow(input) },
  {
    CardLorebookField(input.page.attachments, input.page.copy.lorebooks.cardLorebook, input.enabled) {
      input.edit(CharacterEdit.PickForCard(it))
    }
  },
  input.page.stored?.character?.assets?.takeIf { it.isNotEmpty() }?.let { assets -> { AssetsRow(assets) } },
)

@Composable
private fun AvatarRow(input: PanelInput) {
  val spacing = GlorianaTheme.spacing
  val picker = rememberFilePicker(AvatarFiles) { files -> files.firstOrNull()?.let(input.editing.onAvatar) }
  val error = input.page.session.avatarError?.let { avatarErrorText(it) }
  OptionalField(stringResource(Res.string.field_avatar)) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
        CharacterPicture(
          input.page.edited.pictureId,
          input.copy.name,
          input.page.avatarPath,
          Modifier.size(AvatarPreview).clip(GlorianaTheme.shapes.panel),
        )
        GlorianaButton(
          stringResource(Res.string.choose_image),
          picker::pick,
          icon = Res.drawable.ic_image,
          enabled = input.enabled,
        )
        if (input.copy.avatar != null) {
          GlorianaButton(
            stringResource(Res.string.remove),
            { input.edit(CharacterEdit.SetAvatar(null)) },
            kind = ButtonKind.Ghost,
            enabled = input.enabled,
          )
        }
      }
      FieldNote(AnnotatedString(stringResource(Res.string.avatar_hint)), error)
    }
  }
}

@Composable
private fun avatarErrorText(error: AvatarError): String = stringResource(
  when (error.problem) {
    AvatarProblem.CantBeOpened -> Res.string.avatar_cant_open
    AvatarProblem.NotAnImage -> Res.string.avatar_not_image
    AvatarProblem.Storage -> Res.string.avatar_storage
  },
  error.fileName,
)

@Composable
private fun TagsRow(input: PanelInput) {
  val label = stringResource(Res.string.field_tags)
  if (input.page.stored?.partial == true) {
    LabelledField(label) {
      RetryNote(
        stringResource(Res.string.field_tags_unreadable),
        Res.string.field_tags_unreadable_detail,
        onRetry = input.editing.onRetry,
      )
    }
    return
  }
  KeptInViewWhileFocused {
    OptionalField(label, AnnotatedString(stringResource(Res.string.tags_hint))) {
      GlorianaTextField(
        input.copy.tagsText,
        { input.edit(CharacterEdit.SetTags(it)) },
        Modifier.fillMaxWidth(),
        enabled = input.enabled,
        placeholder = stringResource(Res.string.tags_placeholder),
      )
    }
  }
}

@Composable
private fun AssetsRow(assets: List<CharacterAsset>) {
  val spacing = GlorianaTheme.spacing
  LabelledField(stringResource(Res.string.field_assets)) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      assets.forEach { AssetLine(it) }
    }
  }
}

@Composable
private fun AssetLine(asset: CharacterAsset) {
  val colors = GlorianaTheme.colors
  val tile = Modifier.size(AssetTileSize).background(colors.surface2, GlorianaTheme.shapes.control)
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12),
  ) {
    val icon = if (asset.type.lowercase() in ImageKinds) Res.drawable.ic_image else Res.drawable.ic_draft
    Box(tile, Alignment.Center) {
      Icon(painterResource(icon), null, tint = colors.textMuted)
    }
    Column {
      Text(asset.name, style = GlorianaTheme.type.material.bodyLarge, color = colors.text)
      Text(
        stringResource(Res.string.asset_kind, assetKind(asset.type), asset.extension.uppercase()),
        style = GlorianaTheme.type.material.bodyMedium,
        color = colors.textMuted,
      )
    }
  }
}

fun assetKind(type: String): String = type.replace('_', ' ').replaceFirstChar { it.uppercase() }
