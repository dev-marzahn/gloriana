package dev.marzahn.gloriana.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.start_tab_row_click
import dev.marzahn.gloriana.ui.state.updateAndClaim
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

data class ChoiceSheetState<F>(val failure: F? = null, val saving: Boolean = false)

sealed interface ChoiceSheetIntent<out T> {
  data object Open : ChoiceSheetIntent<Nothing>

  data class Pick<T>(val choice: T) : ChoiceSheetIntent<T>

  data object Close : ChoiceSheetIntent<Nothing>
}

internal class SingleChoiceController<T, F>(
  private val scope: CoroutineScope,
  private val current: () -> T,
  private val save: suspend (T) -> F?,
  private val onSaved: suspend (T) -> Unit = {},
) {
  private val state = MutableStateFlow<ChoiceSheetState<F>?>(null)

  val sheet: StateFlow<ChoiceSheetState<F>?> = state.asStateFlow()

  fun on(intent: ChoiceSheetIntent<T>) {
    when (intent) {
      ChoiceSheetIntent.Open -> state.update { it ?: ChoiceSheetState() }
      is ChoiceSheetIntent.Pick -> pick(intent.choice)
      ChoiceSheetIntent.Close -> state.update { open -> if (open?.saving == true) open else null }
    }
  }

  private fun pick(choice: T) {
    if (choice == current()) {
      on(ChoiceSheetIntent.Close)
      return
    }
    state.updateAndClaim { open ->
      val ready = open?.takeUnless { it.saving }
      if (ready == null) open to null else ready.copy(saving = true) to Unit
    } ?: return
    scope.launch {
      val failure = save(choice)
      state.update { failure?.let(::ChoiceSheetState) }
      if (failure == null) onSaved(choice)
    }
  }
}

@Composable
internal fun ChoiceSettingRow(
  name: StringResource,
  valueLabel: String,
  description: StringResource,
  explanation: StringResource,
  icon: DrawableResource,
  density: ListDensity,
  onOpen: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val spoken = stringResource(description, valueLabel)
  val clickLabel = stringResource(Res.string.start_tab_row_click)
  ListRow(
    name = stringResource(name),
    line = RowLine.Plain(valueLabel),
    onClick = onOpen,
    modifier = modifier.clearAndSetSemantics {
      contentDescription = spoken
      role = Role.Button
      onClick(clickLabel) {
        onOpen()
        true
      }
    },
    density = density,
    thirdLine = RowLine.Explanation(stringResource(explanation)).takeUnless { density == ListDensity.Pane },
    trailing = { SettingsTrailingIcon(SettingsRowEnd.Choice) },
    avatar = { RowTile(icon, density) },
  )
}
