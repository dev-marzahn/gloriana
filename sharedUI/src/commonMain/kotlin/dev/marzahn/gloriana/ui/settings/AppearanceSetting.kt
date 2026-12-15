package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.settings.Appearance
import dev.marzahn.gloriana.logic.settings.AppearanceFailure
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.SingleChoiceSheet
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.appearance
import dev.marzahn.gloriana.ui.resources.appearance_choice_text
import dev.marzahn.gloriana.ui.resources.appearance_dark
import dev.marzahn.gloriana.ui.resources.appearance_dark_line
import dev.marzahn.gloriana.ui.resources.appearance_light
import dev.marzahn.gloriana.ui.resources.appearance_light_line
import dev.marzahn.gloriana.ui.resources.appearance_not_changed
import dev.marzahn.gloriana.ui.resources.appearance_not_changed_detail
import dev.marzahn.gloriana.ui.resources.appearance_not_changed_storage
import dev.marzahn.gloriana.ui.resources.appearance_not_changed_storage_detail
import dev.marzahn.gloriana.ui.resources.appearance_row
import dev.marzahn.gloriana.ui.resources.appearance_row_description
import dev.marzahn.gloriana.ui.resources.appearance_system
import dev.marzahn.gloriana.ui.resources.appearance_system_line
import dev.marzahn.gloriana.ui.resources.ic_contrast_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val AppearanceFailure.headline: StringResource
  get() = when (this) {
    AppearanceFailure.NotChanged -> Res.string.appearance_not_changed
    AppearanceFailure.NoStorage -> Res.string.appearance_not_changed_storage
  }

private val AppearanceFailure.detail: StringResource
  get() = when (this) {
    AppearanceFailure.NotChanged -> Res.string.appearance_not_changed_detail
    AppearanceFailure.NoStorage -> Res.string.appearance_not_changed_storage_detail
  }

internal val Appearance.label: StringResource
  get() = when (this) {
    Appearance.SystemDefault -> Res.string.appearance_system
    Appearance.Light -> Res.string.appearance_light
    Appearance.Dark -> Res.string.appearance_dark
  }

private val Appearance.line: StringResource
  get() = when (this) {
    Appearance.SystemDefault -> Res.string.appearance_system_line
    Appearance.Light -> Res.string.appearance_light_line
    Appearance.Dark -> Res.string.appearance_dark_line
  }

@Composable
internal fun AppearanceRow(
  choice: Appearance,
  density: ListDensity,
  onOpen: () -> Unit,
  modifier: Modifier = Modifier,
) {
  ChoiceSettingRow(
    name = Res.string.appearance,
    valueLabel = stringResource(choice.label),
    description = Res.string.appearance_row_description,
    explanation = Res.string.appearance_row,
    icon = Res.drawable.ic_contrast_20,
    density = density,
    onOpen = onOpen,
    modifier = modifier,
  )
}

@Composable
internal fun AppearanceChoiceSheet(
  current: Appearance,
  choice: ChoiceSheetState<AppearanceFailure>,
  onPick: (Appearance) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  SingleChoiceSheet(
    title = stringResource(Res.string.appearance),
    subtitle = stringResource(Res.string.appearance_choice_text),
    options = Appearance.entries,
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
