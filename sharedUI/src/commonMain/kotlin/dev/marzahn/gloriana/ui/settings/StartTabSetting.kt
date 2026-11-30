package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import dev.marzahn.gloriana.logic.settings.StartTab
import dev.marzahn.gloriana.logic.settings.StartTabFailure
import dev.marzahn.gloriana.logic.settings.Tab
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaRadioButton
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.SheetButtons
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.ic_home_20
import dev.marzahn.gloriana.ui.resources.snack_start_tab_chats
import dev.marzahn.gloriana.ui.resources.snack_start_tab_last_used
import dev.marzahn.gloriana.ui.resources.snack_start_tab_library
import dev.marzahn.gloriana.ui.resources.snack_start_tab_settings
import dev.marzahn.gloriana.ui.resources.start_tab
import dev.marzahn.gloriana.ui.resources.start_tab_choice_text
import dev.marzahn.gloriana.ui.resources.start_tab_fixed_line
import dev.marzahn.gloriana.ui.resources.start_tab_last_used
import dev.marzahn.gloriana.ui.resources.start_tab_last_used_line
import dev.marzahn.gloriana.ui.resources.start_tab_not_changed
import dev.marzahn.gloriana.ui.resources.start_tab_not_changed_detail
import dev.marzahn.gloriana.ui.resources.start_tab_not_changed_storage
import dev.marzahn.gloriana.ui.resources.start_tab_not_changed_storage_detail
import dev.marzahn.gloriana.ui.resources.start_tab_row
import dev.marzahn.gloriana.ui.resources.start_tab_row_click
import dev.marzahn.gloriana.ui.resources.start_tab_row_description
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.SheetStyle
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val StartTabFailure.headline: StringResource
  get() = when (this) {
    StartTabFailure.NotChanged -> Res.string.start_tab_not_changed
    StartTabFailure.NoStorage -> Res.string.start_tab_not_changed_storage
  }

private val StartTabFailure.detail: StringResource
  get() = when (this) {
    StartTabFailure.NotChanged -> Res.string.start_tab_not_changed_detail
    StartTabFailure.NoStorage -> Res.string.start_tab_not_changed_storage_detail
  }

data class StartTabChoice(val failure: StartTabFailure? = null, val saving: Boolean = false)

sealed interface StartTabIntent {
  data object Open : StartTabIntent

  data class Pick(val choice: StartTab) : StartTabIntent

  data object Close : StartTabIntent
}

internal val StartTab.label: StringResource
  get() = when (this) {
    StartTab.LastTabUsed -> Res.string.start_tab_last_used
    is StartTab.Fixed -> Destination.of(tab).label
  }

internal val StartTab.savedMessage: StringResource
  get() = when (this) {
    StartTab.LastTabUsed -> Res.string.snack_start_tab_last_used
    is StartTab.Fixed -> when (tab) {
      Tab.Chats -> Res.string.snack_start_tab_chats
      Tab.Library -> Res.string.snack_start_tab_library
      Tab.Settings -> Res.string.snack_start_tab_settings
    }
  }

private val StartTab.line: StringResource
  get() = when (this) {
    StartTab.LastTabUsed -> Res.string.start_tab_last_used_line
    is StartTab.Fixed -> Res.string.start_tab_fixed_line
  }

@Composable
internal fun StartTabRow(choice: StartTab, density: ListDensity, onOpen: () -> Unit, modifier: Modifier = Modifier) {
  val choiceLabel = stringResource(choice.label)
  val description = stringResource(Res.string.start_tab_row_description, choiceLabel)
  val clickLabel = stringResource(Res.string.start_tab_row_click)
  ListRow(
    name = stringResource(Res.string.start_tab),
    line = RowLine.Plain(choiceLabel),
    onClick = onOpen,
    modifier = modifier.clearAndSetSemantics {
      contentDescription = description
      role = Role.Button
      onClick(clickLabel) {
        onOpen()
        true
      }
    },
    density = density,
    thirdLine = RowLine.Explanation(stringResource(Res.string.start_tab_row))
      .takeUnless { density == ListDensity.Pane },
    avatar = { RowTile(Res.drawable.ic_home_20, density) },
  )
}

@Composable
internal fun StartTabChoiceSheet(
  current: StartTab,
  choice: StartTabChoice,
  onPick: (StartTab) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val title = stringResource(Res.string.start_tab)
  GlorianaSheet(onDismiss, modifier) {
    Text(title, style = type.headlineSmall, color = colors.text)
    Text(
      stringResource(Res.string.start_tab_choice_text),
      Modifier.padding(top = spacing.s8, bottom = spacing.s16),
      style = type.bodyMedium,
      color = colors.textMuted,
    )
    choice.failure?.let { failure ->
      NoteCard(Modifier.padding(bottom = spacing.s16)) {
        NoteLine(boldThenPlain(stringResource(failure.headline), stringResource(failure.detail)))
      }
    }
    Column(Modifier.selectableGroup().semantics { contentDescription = title }) {
      StartTab.choices.forEach { option -> StartTabOption(option, option == current) { onPick(option) } }
    }
    if (GlorianaTheme.widthClass.sheetStyle == SheetStyle.Dialog) {
      SheetButtons(Modifier.padding(top = spacing.s16)) { buttonModifier ->
        GlorianaButton(stringResource(Res.string.cancel), onDismiss, buttonModifier, kind = ButtonKind.Ghost)
      }
    }
  }
}

@Composable
private fun StartTabOption(option: StartTab, selected: Boolean, onSelect: () -> Unit) {
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Row(
    Modifier
      .fillMaxWidth()
      .selectable(selected, role = Role.RadioButton, onClick = onSelect)
      .padding(vertical = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    GlorianaRadioButton(selected, onClick = null)
    Column(Modifier.weight(1f)) {
      Text(stringResource(option.label), style = type.titleMedium, color = colors.text)
      Text(stringResource(option.line), style = type.bodyMedium, color = colors.textMuted)
    }
  }
}
