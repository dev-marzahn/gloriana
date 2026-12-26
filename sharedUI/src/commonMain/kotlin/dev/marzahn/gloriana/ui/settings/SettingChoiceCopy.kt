package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.SingleChoiceSheet
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal class ChoiceFailureCopy(val headline: StringResource, val detail: StringResource)

internal class SettingChoiceCopy<T, F>(
  val title: StringResource,
  val subtitle: StringResource,
  val options: List<T>,
  val labelOf: (T) -> StringResource,
  val lineOf: (T) -> StringResource,
  val failureCopy: (F) -> ChoiceFailureCopy,
)

@Composable
internal fun <T, F> SettingChoiceSheet(
  copy: SettingChoiceCopy<T, F>,
  current: T,
  choice: ChoiceSheetState<F>,
  onPick: (T) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  SingleChoiceSheet(
    title = stringResource(copy.title),
    subtitle = stringResource(copy.subtitle),
    options = copy.options,
    current = current,
    labelOf = { stringResource(copy.labelOf(it)) },
    lineOf = { stringResource(copy.lineOf(it)) },
    onPick = onPick,
    onDismiss = onDismiss,
    modifier = modifier,
    notice = choice.failure?.let { failure ->
      { ChoiceFailureNote(copy.failureCopy(failure)) }
    },
  )
}

@Composable
internal fun ChoiceFailureNote(copy: ChoiceFailureCopy) {
  NoteCard(Modifier.padding(bottom = GlorianaTheme.spacing.s16)) {
    NoteLine(boldThenPlain(stringResource(copy.headline), stringResource(copy.detail)))
  }
}
