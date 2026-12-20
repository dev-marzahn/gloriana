package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.LorebooksOnUpdate
import dev.marzahn.gloriana.ui.characters.FocusFirstForKeyboard
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ChoiceRow
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaCheckbox
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.files.ImportDisabledHint
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.already_copy
import dev.marzahn.gloriana.ui.resources.already_rest
import dev.marzahn.gloriana.ui.resources.already_text
import dev.marzahn.gloriana.ui.resources.already_text_json
import dev.marzahn.gloriana.ui.resources.already_text_json_lorebook_attached
import dev.marzahn.gloriana.ui.resources.already_text_json_lorebook_refreshes
import dev.marzahn.gloriana.ui.resources.already_text_json_lorebooks_beside
import dev.marzahn.gloriana.ui.resources.already_text_json_lorebooks_stay
import dev.marzahn.gloriana.ui.resources.already_text_lorebook_attached
import dev.marzahn.gloriana.ui.resources.already_text_lorebook_refreshes
import dev.marzahn.gloriana.ui.resources.already_text_lorebooks_beside
import dev.marzahn.gloriana.ui.resources.already_text_lorebooks_stay
import dev.marzahn.gloriana.ui.resources.already_title
import dev.marzahn.gloriana.ui.resources.already_update
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.create_import
import dev.marzahn.gloriana.ui.resources.create_import_folder
import dev.marzahn.gloriana.ui.resources.create_import_folder_text
import dev.marzahn.gloriana.ui.resources.create_import_text
import dev.marzahn.gloriana.ui.resources.create_import_zip
import dev.marzahn.gloriana.ui.resources.create_import_zip_text
import dev.marzahn.gloriana.ui.resources.create_janitor
import dev.marzahn.gloriana.ui.resources.create_janitor_text
import dev.marzahn.gloriana.ui.resources.create_title
import dev.marzahn.gloriana.ui.resources.create_write
import dev.marzahn.gloriana.ui.resources.create_write_text
import dev.marzahn.gloriana.ui.resources.ic_content_copy_20
import dev.marzahn.gloriana.ui.resources.ic_drive_folder_upload
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.resources.ic_file_open
import dev.marzahn.gloriana.ui.resources.ic_folder_zip
import dev.marzahn.gloriana.ui.resources.ic_travel_explore
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.SheetStyle
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val RowTileSize = 40.dp
private val RowIconSize = 24.dp

@Composable
fun CreateSheet(
  onImport: () -> Unit,
  onWrite: () -> Unit,
  onFromJanitor: () -> Unit,
  onDismiss: () -> Unit,
  importDisabled: Boolean,
  onImportFolder: () -> Unit,
  onImportZip: () -> Unit,
  bulkImportDisabled: Boolean,
  modifier: Modifier = Modifier,
) {
  GlorianaSheet(onDismiss, modifier) {
    SheetTitle(stringResource(Res.string.create_title))
    Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
      CreateRow(
        Res.drawable.ic_file_open,
        Res.string.create_import,
        Res.string.create_import_text,
        onImport,
        enabled = !importDisabled,
      )
      CreateRow(
        Res.drawable.ic_drive_folder_upload,
        Res.string.create_import_folder,
        Res.string.create_import_folder_text,
        onImportFolder,
        enabled = !bulkImportDisabled,
      )
      CreateRow(
        Res.drawable.ic_folder_zip,
        Res.string.create_import_zip,
        Res.string.create_import_zip_text,
        onImportZip,
        enabled = !bulkImportDisabled,
      )
      CreateRow(Res.drawable.ic_edit, Res.string.create_write, Res.string.create_write_text, onWrite, enabled = true)
      CreateRow(
        Res.drawable.ic_travel_explore,
        Res.string.create_janitor,
        Res.string.create_janitor_text,
        onFromJanitor,
        enabled = true,
      )
    }
  }
}

@Composable
fun SheetTitle(text: String, modifier: Modifier = Modifier) {
  Text(
    text,
    modifier.padding(bottom = GlorianaTheme.spacing.s16),
    style = GlorianaTheme.type.material.headlineSmall,
    color = GlorianaTheme.colors.text,
  )
}

@Composable
fun CreateRow(
  icon: DrawableResource,
  title: StringResource,
  line: StringResource,
  onClick: () -> Unit,
  enabled: Boolean,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  Row(
    modifier
      .fillMaxWidth()
      .tappable(shape, enabled = enabled, onClick = onClick)
      .padding(GlorianaTheme.spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12),
  ) {
    Box(Modifier.size(RowTileSize).background(colors.surface2, shape), contentAlignment = Alignment.Center) {
      Icon(painterResource(icon), null, Modifier.size(RowIconSize), tint = colors.textMuted.disabledUnless(enabled))
    }
    Column(Modifier.weight(1f)) {
      val type = GlorianaTheme.type.material
      Text(stringResource(title), style = type.titleMedium, color = colors.text.disabledUnless(enabled))
      Text(stringResource(line), style = type.bodyMedium, color = colors.textMuted.disabledUnless(enabled))
      if (!enabled) ImportDisabledHint()
    }
  }
}

@Composable
fun AlreadyInLibrarySheet(
  question: AlreadyInLibrary,
  onAnswer: (AlreadyInLibraryAnswer) -> Unit,
  modifier: Modifier = Modifier,
) {
  var forTheRest by rememberSaveable(question) { mutableStateOf(false) }
  val answer = { choice: AlreadyInLibraryChoice -> onAnswer(AlreadyInLibraryAnswer(choice, forTheRest)) }
  val cancelFocus = remember { FocusRequester() }
  val name = question.existing.name
  GlorianaSheet({ answer(AlreadyInLibraryChoice.Cancel) }, modifier) {
    SheetTitle(stringResource(Res.string.already_title, name))
    Text(
      alreadyInLibraryText(question),
      Modifier.padding(bottom = GlorianaTheme.spacing.s16),
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
    )
    if (question.filesLeftAfterThis > 0) RestOfImportRow(forTheRest) { forTheRest = it }
    val copy = @Composable { buttonModifier: Modifier ->
      val label = stringResource(Res.string.already_copy)
      val icon = Res.drawable.ic_content_copy_20
      GlorianaButton(label, { answer(AlreadyInLibraryChoice.Copy) }, buttonModifier, icon = icon)
    }
    val update = @Composable { buttonModifier: Modifier ->
      val label = stringResource(Res.string.already_update, name)
      GlorianaButton(label, { answer(AlreadyInLibraryChoice.Update) }, buttonModifier, kind = ButtonKind.Danger)
    }
    val cancel = @Composable { buttonModifier: Modifier ->
      val label = stringResource(Res.string.cancel)
      val focused = buttonModifier.focusRequester(cancelFocus)
      GlorianaButton(label, { answer(AlreadyInLibraryChoice.Cancel) }, focused, kind = ButtonKind.Ghost)
    }
    SheetButtons(listOf(copy, update, cancel), listOf(cancel, copy, update))
    FocusFirstForKeyboard(cancelFocus)
  }
}

@Composable
private fun alreadyInLibraryText(question: AlreadyInLibrary): String {
  val file = question.fileName
  val json = question.fileHoldsNoFiles
  return when (val lorebooks = question.lorebooks) {
    LorebooksOnUpdate.NoneInvolved ->
      stringResource(if (json) Res.string.already_text_json else Res.string.already_text, file)
    LorebooksOnUpdate.StayAttached -> stringResource(
      if (json) Res.string.already_text_json_lorebooks_stay else Res.string.already_text_lorebooks_stay,
      file,
    )
    LorebooksOnUpdate.FileAttachedBeside -> stringResource(
      if (json) Res.string.already_text_json_lorebooks_beside else Res.string.already_text_lorebooks_beside,
      file,
    )
    is LorebooksOnUpdate.FileRefreshes -> stringResource(
      if (json) Res.string.already_text_json_lorebook_refreshes else Res.string.already_text_lorebook_refreshes,
      file,
      lorebooks.lorebookName,
    )
    LorebooksOnUpdate.FileAttached -> stringResource(
      if (json) Res.string.already_text_json_lorebook_attached else Res.string.already_text_lorebook_attached,
      file,
    )
  }
}

@Composable
private fun RestOfImportRow(checked: Boolean, onChange: (Boolean) -> Unit) {
  ChoiceRow(checked, Role.Checkbox, { onChange(!checked) }, Modifier.fillMaxWidth()) { source ->
    Row(
      Modifier.fillMaxWidth().padding(bottom = GlorianaTheme.spacing.s16),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      GlorianaCheckbox(checked, onCheckedChange = null, interactionSource = source)
      Text(
        stringResource(Res.string.already_rest),
        style = GlorianaTheme.type.material.bodyLarge,
        color = GlorianaTheme.colors.text,
      )
    }
  }
}

@Composable
fun SheetButtons(
  stacked: List<@Composable (Modifier) -> Unit>,
  inRow: List<@Composable (Modifier) -> Unit>,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  when (GlorianaTheme.widthClass.sheetStyle) {
    SheetStyle.BottomSheet -> Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      stacked.forEach { it(Modifier.fillMaxWidth()) }
    }
    SheetStyle.Dialog -> FlowRow(
      modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(spacing.s8, Alignment.End),
      verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
      inRow.forEach { it(Modifier) }
    }
  }
}
