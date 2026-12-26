package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.DockedBarReach
import dev.marzahn.gloriana.ui.components.FadingSidewaysRow
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.components.commandKeyIsMeta
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_list
import dev.marzahn.gloriana.ui.resources.long_field_all_macros
import dev.marzahn.gloriana.ui.resources.long_field_all_macros_ctrl
import dev.marzahn.gloriana.ui.resources.long_field_all_macros_ctrl_spoken
import dev.marzahn.gloriana.ui.resources.long_field_all_macros_meta
import dev.marzahn.gloriana.ui.resources.long_field_all_macros_meta_spoken
import dev.marzahn.gloriana.ui.resources.long_field_macro_spoken
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal const val MACRO_ROW_TAG = "macroRow"
private val MacroTarget = 48.dp
private val AllMacrosFace = 24.dp

@Composable
internal fun MacroRow(macros: List<FieldMacro>, onInsert: (FieldMacro) -> Unit, onAllMacros: () -> Unit) {
  val spacing = GlorianaTheme.spacing
  val below = spacing.s8
  val above = below + DockedBarReach
  val beside = (MacroTarget - AllMacrosFace) / 2
  CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
    Row(
      Modifier.fillMaxWidth().testTag(MACRO_ROW_TAG).reachingAbove(DockedBarReach),
      verticalAlignment = Alignment.Bottom,
    ) {
      FadingSidewaysRow(
        Modifier.weight(1f),
        contentPadding = PaddingValues(start = GlorianaTheme.gutter),
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
      ) {
        macros.forEach { macro -> MacroChip(macro, PaddingValues(top = above, bottom = below), onInsert) }
      }
      AllMacrosButton(PaddingValues(start = beside, top = above, end = beside, bottom = below), onAllMacros)
    }
  }
}

@Composable
private fun AllMacrosButton(target: PaddingValues, onClick: () -> Unit) {
  val label = when {
    !isHardwareKeyboardThere() -> AllMacrosLabel.Plain
    commandKeyIsMeta -> AllMacrosLabel.WithMetaShortcut
    else -> AllMacrosLabel.WithCtrlShortcut
  }
  GlorianaTooltip(stringResource(label.shown)) {
    GlorianaIconButton(
      Res.drawable.ic_list,
      stringResource(label.spoken),
      onClick,
      size = AllMacrosFace,
      takesFocus = false,
      targetPadding = target,
    )
  }
}

private enum class AllMacrosLabel(val shown: StringResource, val spoken: StringResource) {
  Plain(Res.string.long_field_all_macros, Res.string.long_field_all_macros),
  WithCtrlShortcut(Res.string.long_field_all_macros_ctrl, Res.string.long_field_all_macros_ctrl_spoken),
  WithMetaShortcut(Res.string.long_field_all_macros_meta, Res.string.long_field_all_macros_meta_spoken),
}

private fun Modifier.reachingAbove(reach: Dp): Modifier = layout { measurable, constraints ->
  val reachPx = reach.roundToPx()
  val placeable = measurable.measure(constraints.offset(vertical = reachPx))
  layout(placeable.width, (placeable.height - reachPx).coerceAtLeast(0)) { placeable.place(0, -reachPx) }
}

@Composable
private fun MacroChip(macro: FieldMacro, target: PaddingValues, onInsert: (FieldMacro) -> Unit) {
  GlorianaButton(
    macro.written,
    { onInsert(macro) },
    kind = ButtonKind.Secondary,
    size = ButtonSize.ExtraSmall,
    spokenLabel = stringResource(Res.string.long_field_macro_spoken, macro.spokenName(), stringResource(macro.meaning)),
    labelLines = 1,
    targetPadding = target,
    takesFocus = false,
  )
}
