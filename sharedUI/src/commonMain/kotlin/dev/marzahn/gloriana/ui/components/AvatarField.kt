package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.avatar_cant_open
import dev.marzahn.gloriana.ui.resources.avatar_not_image
import dev.marzahn.gloriana.ui.resources.avatar_storage
import dev.marzahn.gloriana.ui.resources.choose_image
import dev.marzahn.gloriana.ui.resources.field_avatar
import dev.marzahn.gloriana.ui.resources.ic_image
import dev.marzahn.gloriana.ui.resources.remove
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

enum class AvatarProblem { CantBeOpened, NotAnImage, Storage }

data class AvatarError(val fileName: String, val problem: AvatarProblem)

val AvatarImageFiles = FileChoice.images(several = false)

fun AvatarPick.Failure.toAvatarError(fileName: String): AvatarError = when (this) {
  AvatarPick.CantBeOpened, AvatarPick.Failed -> AvatarError(fileName, AvatarProblem.CantBeOpened)
  AvatarPick.NotAnImage -> AvatarError(fileName, AvatarProblem.NotAnImage)
  AvatarPick.StorageFull -> AvatarError(fileName, AvatarProblem.Storage)
}

@Composable
fun AvatarField(
  hasAvatar: Boolean,
  hint: String,
  error: AvatarError?,
  onChoose: () -> Unit,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  preview: @Composable () -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val errorText = error?.let { avatarErrorText(it) }
  LabelledField(stringResource(Res.string.field_avatar), modifier, optional = true) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      preview()
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
        GlorianaButton(
          stringResource(Res.string.choose_image),
          onChoose,
          icon = Res.drawable.ic_image,
          enabled = enabled,
        )
        if (hasAvatar) {
          GlorianaButton(
            stringResource(Res.string.remove),
            onRemove,
            kind = ButtonKind.Ghost,
            enabled = enabled,
          )
        }
      }
      FieldNote(AnnotatedString(hint), errorText)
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
