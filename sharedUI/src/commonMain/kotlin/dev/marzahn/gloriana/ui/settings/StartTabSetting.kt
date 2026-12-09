package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.settings.StartTab
import dev.marzahn.gloriana.logic.settings.StartTabFailure
import dev.marzahn.gloriana.logic.settings.Tab
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.SingleChoiceSheet
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.resources.Res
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
import dev.marzahn.gloriana.ui.resources.start_tab_row_description
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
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
  ChoiceSettingRow(
    name = Res.string.start_tab,
    valueLabel = stringResource(choice.label),
    description = Res.string.start_tab_row_description,
    explanation = Res.string.start_tab_row,
    icon = Res.drawable.ic_home_20,
    density = density,
    onOpen = onOpen,
    modifier = modifier,
  )
}

@Composable
internal fun StartTabChoiceSheet(
  current: StartTab,
  choice: ChoiceSheetState<StartTabFailure>,
  onPick: (StartTab) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  SingleChoiceSheet(
    title = stringResource(Res.string.start_tab),
    subtitle = stringResource(Res.string.start_tab_choice_text),
    options = StartTab.choices,
    current = current,
    labelOf = { stringResource(it.label) },
    lineOf = { stringResource(it.line) },
    onPick = onPick,
    onDismiss = onDismiss,
    modifier = modifier,
    notice = choice.failure?.let { failure ->
      {
        NoteCard(Modifier.padding(bottom = spacing.s16)) {
          NoteLine(boldThenPlain(stringResource(failure.headline), stringResource(failure.detail)))
        }
      }
    },
  )
}
