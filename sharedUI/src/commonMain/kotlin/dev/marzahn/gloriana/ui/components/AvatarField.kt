package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.avatar_cant_open
import dev.marzahn.gloriana.ui.resources.avatar_not_image
import dev.marzahn.gloriana.ui.resources.avatar_removed
import dev.marzahn.gloriana.ui.resources.avatar_storage
import dev.marzahn.gloriana.ui.resources.choose_image
import dev.marzahn.gloriana.ui.resources.field_avatar
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.ic_image
import dev.marzahn.gloriana.ui.resources.remove_avatar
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
  val errorText = error?.let { avatarErrorText(it) }
  val removedText = stringResource(Res.string.avatar_removed)
  val chooseFocus = remember { FocusRequester() }
  var announcement by remember { mutableStateOf<String?>(null) }
  var removedEvent by remember { mutableIntStateOf(0) }

  LaunchedEffect(hasAvatar) {
    if (hasAvatar) announcement = null
  }

  LabelledField(stringResource(Res.string.field_avatar), modifier, optional = true) {
    Column(verticalArrangement = Arrangement.spacedBy(FieldHintGap)) {
      AvatarControls(
        hasAvatar = hasAvatar,
        enabled = enabled,
        chooseFocus = chooseFocus,
        announcement = announcement,
        removedEvent = removedEvent,
        onChoose = {
          announcement = null
          onChoose()
        },
        onRemove = {
          onRemove()
          chooseFocus.requestFocus()
          removedEvent += 1
          announcement = removedText
        },
        preview = preview,
      )
      FieldNote(AnnotatedString(hint), errorText)
    }
  }
}

@Composable
private fun AvatarControls(
  hasAvatar: Boolean,
  enabled: Boolean,
  chooseFocus: FocusRequester,
  announcement: String?,
  removedEvent: Int,
  onChoose: () -> Unit,
  onRemove: () -> Unit,
  preview: @Composable () -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val chooseLabel = stringResource(Res.string.choose_image)
  val removeLabel = stringResource(Res.string.remove_avatar)
  val currentPreview by rememberUpdatedState(preview)
  val movablePreview = remember {
    movableContentOf {
      Box(Modifier.size(AvatarSize.Header.side)) { currentPreview() }
    }
  }
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    if (fitsOnOneRow(chooseLabel, maxWidth)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        movablePreview()
        Spacer(Modifier.width(spacing.s12))
        AddRow(
          chooseLabel,
          onChoose,
          AddRowSize.S,
          Modifier.weight(1f).focusRequester(chooseFocus),
          enabled = enabled,
          icon = Res.drawable.ic_image,
        )
        Spacer(Modifier.width(spacing.s8))
        if (hasAvatar) RemoveAvatarButton(removeLabel, enabled, onRemove) else Spacer(Modifier.size(IconButtonSize))
      }
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
          movablePreview()
          if (hasAvatar) RemoveAvatarButton(removeLabel, enabled, onRemove)
        }
        AddRow(
          chooseLabel,
          onChoose,
          AddRowSize.S,
          Modifier.focusRequester(chooseFocus),
          enabled = enabled,
          icon = Res.drawable.ic_image,
        )
      }
    }
    PoliteAnnouncement(announcement, event = removedEvent)
  }
}

@Composable
private fun fitsOnOneRow(label: String, maxWidth: Dp): Boolean {
  val spacing = GlorianaTheme.spacing
  val labelStyle = GlorianaTheme.type.material.labelLarge
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val labelWidth = remember(measurer, label, labelStyle, density) {
    with(density) { measurer.measure(label, labelStyle, softWrap = false).size.width.toDp() }
  }
  val needed = AvatarSize.Header.side + spacing.s12 + addRowWidth(labelWidth, spacing) + spacing.s8 + IconButtonSize
  return needed <= maxWidth
}

@Composable
private fun RemoveAvatarButton(contentDescription: String, enabled: Boolean, onClick: () -> Unit) {
  Box(Modifier.drawnAt(IconButtonSize), contentAlignment = Alignment.Center) {
    GlorianaIconButton(Res.drawable.ic_close, contentDescription, onClick, enabled = enabled)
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
