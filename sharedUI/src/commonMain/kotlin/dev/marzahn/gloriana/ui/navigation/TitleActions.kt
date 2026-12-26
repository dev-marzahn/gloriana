package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.components.IconButtonRow
import dev.marzahn.gloriana.ui.components.IconButtonSize
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.done
import dev.marzahn.gloriana.ui.resources.folder_new
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_create_new_folder
import dev.marzahn.gloriana.ui.resources.ic_drag_indicator
import dev.marzahn.gloriana.ui.resources.ic_swap_vert
import dev.marzahn.gloriana.ui.resources.reorder_hint
import dev.marzahn.gloriana.ui.resources.reorder_hint_keys
import dev.marzahn.gloriana.ui.resources.reorder_kind
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val HintIconSize = 16.dp

@Immutable
data class TitleCreate(
  val onClick: () -> Unit,
  val label: StringResource,
  val description: StringResource,
)

class ReorderControl(
  val kind: String,
  val active: Boolean,
  val onStart: () -> Unit,
  val onDone: () -> Unit,
  val scroll: ScrollableState,
)

class TitleControls(
  val create: TitleCreate? = null,
  val onNewFolder: (() -> Unit)? = null,
  val reorder: ReorderControl? = null,
) {
  val activeReorder: ReorderControl? get() = reorder?.takeIf { it.active }

  val hasIcons: Boolean get() = activeReorder == null && (reorder != null || onNewFolder != null)

  val endsWithIcon: Boolean get() = hasIcons && create == null
}

@Composable
internal fun TitleActions(controls: TitleControls, size: ButtonSize) {
  val activeReorder = controls.activeReorder
  if (activeReorder != null) {
    GlorianaButton(stringResource(Res.string.done), activeReorder.onDone, icon = Res.drawable.ic_check_20, size = size)
    return
  }
  val spacing = GlorianaTheme.spacing
  val dense = GlorianaTheme.widthClass.pointerDense
  val iconSize = if (dense) IconButtonSize else ButtonSize.XS.minHeight
  Row(
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (controls.hasIcons) {
      IconButtonRow {
        controls.reorder?.let { ReorderButton(it, iconSize) }
        controls.onNewFolder?.let { NewFolderButton(it, iconSize) }
      }
    }
    controls.create?.let {
      CreateButton(it, size, if (controls.hasIcons && !dense) PaddingValues(start = spacing.s8) else null)
    }
  }
}

@Composable
private fun CreateButton(create: TitleCreate, size: ButtonSize, targetPadding: PaddingValues?) {
  val description = stringResource(create.description)
  GlorianaTooltip(description) {
    GlorianaButton(
      stringResource(create.label),
      create.onClick,
      icon = Res.drawable.ic_add_20,
      size = size,
      spokenLabel = description,
      targetPadding = targetPadding,
    )
  }
}

@Composable
private fun NewFolderButton(onNewFolder: () -> Unit, size: Dp) {
  val label = stringResource(Res.string.folder_new)
  GlorianaIconButton(
    Res.drawable.ic_create_new_folder,
    label,
    onNewFolder,
    size = size,
    iconSize = ElizabethTokens.iconDefault,
  )
}

@Composable
private fun ReorderButton(reorder: ReorderControl, size: Dp) {
  val label = stringResource(Res.string.reorder_kind, reorder.kind)
  GlorianaIconButton(
    Res.drawable.ic_swap_vert,
    label,
    reorder.onStart,
    size = size,
    iconSize = ElizabethTokens.iconDefault,
  )
}

@Composable
internal fun PinnedReorderHeader(
  scrollState: ScrollableState,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  Column(
    modifier.fillMaxWidth().scrollable(scrollState, Orientation.Vertical, reverseDirection = true),
    content = content,
  )
}

@Composable
internal fun ReorderHint(withKeys: Boolean, inset: Dp, gapBelow: Dp, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Row(
    modifier.fillMaxWidth().padding(start = inset, top = spacing.s8, end = inset, bottom = gapBelow),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s6),
  ) {
    Icon(painterResource(Res.drawable.ic_drag_indicator), null, Modifier.size(HintIconSize), tint = colors.textSubtle)
    Text(
      stringResource(if (withKeys) Res.string.reorder_hint_keys else Res.string.reorder_hint),
      style = GlorianaTheme.type.material.bodySmall,
      color = colors.textSubtle,
    )
  }
}
