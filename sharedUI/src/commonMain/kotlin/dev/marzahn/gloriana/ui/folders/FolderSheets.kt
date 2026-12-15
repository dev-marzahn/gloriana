package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import dev.marzahn.gloriana.logic.folders.FolderDeletePreview
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.Confirmation
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaConfirmation
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.SheetButtons
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.folder_delete_action
import dev.marzahn.gloriana.ui.resources.folder_delete_empty
import dev.marzahn.gloriana.ui.resources.folder_delete_folders_part
import dev.marzahn.gloriana.ui.resources.folder_delete_items_and_folders_to_parent
import dev.marzahn.gloriana.ui.resources.folder_delete_items_and_folders_to_top
import dev.marzahn.gloriana.ui.resources.folder_delete_only_to_parent
import dev.marzahn.gloriana.ui.resources.folder_delete_only_to_top
import dev.marzahn.gloriana.ui.resources.folder_delete_rename_line
import dev.marzahn.gloriana.ui.resources.folder_delete_rename_more
import dev.marzahn.gloriana.ui.resources.folder_delete_title
import dev.marzahn.gloriana.ui.resources.folder_make
import dev.marzahn.gloriana.ui.resources.folder_new
import dev.marzahn.gloriana.ui.resources.folder_rename
import dev.marzahn.gloriana.ui.resources.folder_rename_title
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val MAX_SHOWN_RENAMES = 3

@Composable
fun FolderNameSheet(
  title: String,
  subtitle: String?,
  confirmLabel: String,
  initialName: String,
  error: String?,
  busy: Boolean,
  onNameChange: () -> Unit,
  onSubmit: (String) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var name by remember(initialName) { mutableStateOf(initialName) }
  val focusRequester = remember { FocusRequester() }
  val spacing = GlorianaTheme.spacing
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material

  LaunchedEffect(Unit) { focusRequester.requestFocus() }

  GlorianaSheet(onDismiss = onDismiss, modifier = modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
      Column(verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
        Text(title, style = type.headlineSmall, color = colors.text)
        if (subtitle != null) Text(subtitle, style = type.bodyMedium, color = colors.textMuted)
      }
      LabelledField(stringResource(Res.string.field_name), error = error) {
        GlorianaTextField(
          value = name,
          onValueChange = {
            name = it
            onNameChange()
          },
          modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
          enabled = !busy,
          error = error,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
          keyboardActions = KeyboardActions(onDone = { if (!busy) onSubmit(name) }),
        )
      }
      SheetButtons { buttonModifier ->
        GlorianaButton(
          label = stringResource(Res.string.cancel),
          onClick = onDismiss,
          modifier = buttonModifier,
          kind = ButtonKind.Ghost,
          enabled = !busy,
        )
        GlorianaButton(
          label = confirmLabel,
          onClick = { onSubmit(name) },
          modifier = buttonModifier,
          kind = ButtonKind.Primary,
          icon = Res.drawable.ic_check_20,
          enabled = !busy,
        )
      }
    }
  }
}

@Composable
fun NewFolderSheet(
  subtitle: String,
  error: String?,
  busy: Boolean,
  onNameChange: () -> Unit,
  onCreate: (String) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  FolderNameSheet(
    title = stringResource(Res.string.folder_new),
    subtitle = subtitle,
    confirmLabel = stringResource(Res.string.folder_make),
    initialName = "",
    error = error,
    busy = busy,
    onNameChange = onNameChange,
    onSubmit = onCreate,
    onDismiss = onDismiss,
    modifier = modifier,
  )
}

@Composable
fun RenameFolderSheet(
  currentName: String,
  error: String?,
  busy: Boolean,
  onNameChange: () -> Unit,
  onRename: (String) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  FolderNameSheet(
    title = stringResource(Res.string.folder_rename_title, currentName),
    subtitle = null,
    confirmLabel = stringResource(Res.string.folder_rename),
    initialName = currentName,
    error = error,
    busy = busy,
    onNameChange = onNameChange,
    onSubmit = onRename,
    onDismiss = onDismiss,
    modifier = modifier,
  )
}

@Composable
fun DeleteFolderConfirmation(
  preview: FolderDeletePreview,
  itemPlural: PluralStringResource,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  busy: Boolean = false,
) {
  val lines = buildDeleteFolderLines(preview, itemPlural)
  GlorianaConfirmation(
    confirmation = Confirmation(
      title = stringResource(Res.string.folder_delete_title, preview.folder.name),
      lines = lines,
      confirmLabel = stringResource(Res.string.folder_delete_action),
      cancelLabel = stringResource(Res.string.cancel),
    ),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    modifier = modifier,
    busy = busy,
  )
}

@Composable
internal fun buildDeleteFolderLines(
  preview: FolderDeletePreview,
  itemPlural: PluralStringResource,
): List<String> {
  val lines = mutableListOf<String>()
  val hasItems = preview.directItemCount > 0
  val hasFolders = preview.directFolderCount > 0
  val itemsPart = if (hasItems) {
    pluralStringResource(itemPlural, preview.directItemCount, preview.directItemCount)
  } else {
    null
  }
  val foldersPart = if (hasFolders) {
    pluralStringResource(Res.plurals.folder_delete_folders_part, preview.directFolderCount, preview.directFolderCount)
  } else {
    null
  }
  val parentName = preview.parentName
  val summaryLine = when {
    !hasItems && !hasFolders -> stringResource(Res.string.folder_delete_empty)
    itemsPart != null && foldersPart != null -> if (parentName != null) {
      stringResource(Res.string.folder_delete_items_and_folders_to_parent, itemsPart, foldersPart, parentName)
    } else {
      stringResource(Res.string.folder_delete_items_and_folders_to_top, itemsPart, foldersPart)
    }
    else -> {
      val single = itemsPart ?: checkNotNull(foldersPart)
      val count = if (itemsPart != null) preview.directItemCount else preview.directFolderCount
      if (parentName != null) {
        pluralStringResource(Res.plurals.folder_delete_only_to_parent, count, single, parentName)
      } else {
        pluralStringResource(Res.plurals.folder_delete_only_to_top, count, single)
      }
    }
  }
  lines.add(summaryLine)
  val shownRenames = preview.renames.take(MAX_SHOWN_RENAMES)
  for (rename in shownRenames) {
    lines.add(stringResource(Res.string.folder_delete_rename_line, rename.fromName, rename.toName))
  }
  val extra = preview.renames.size - shownRenames.size
  if (extra > 0) lines.add(stringResource(Res.string.folder_delete_rename_more, extra))
  return lines
}
