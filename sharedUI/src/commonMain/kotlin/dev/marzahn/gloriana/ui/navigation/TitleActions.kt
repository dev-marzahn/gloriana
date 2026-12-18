package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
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

@Composable
internal fun TitleActions(
  create: TitleCreate?,
  reorder: ReorderControl?,
  size: ButtonSize,
  onNewFolder: (() -> Unit)? = null,
) {
  Row(horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    when {
      reorder?.active == true ->
        GlorianaButton(stringResource(Res.string.done), reorder.onDone, icon = Res.drawable.ic_check_20, size = size)
      else -> {
        reorder?.let { ReorderButton(it) }
        onNewFolder?.let { NewFolderButton(it) }
        create?.let { CreateButton(it, size) }
      }
    }
  }
}

@Composable
private fun CreateButton(create: TitleCreate, size: ButtonSize) {
  val label = stringResource(create.label)
  val description = stringResource(create.description)
  GlorianaTooltip(description) {
    GlorianaButton(label, create.onClick, icon = Res.drawable.ic_add_20, size = size, spokenLabel = description)
  }
}

@Composable
private fun NewFolderButton(onNewFolder: () -> Unit) {
  val label = stringResource(Res.string.folder_new)
  GlorianaTooltip(label) { GlorianaIconButton(Res.drawable.ic_create_new_folder, label, onNewFolder) }
}

@Composable
private fun ReorderButton(reorder: ReorderControl) {
  val label = stringResource(Res.string.reorder_kind, reorder.kind)
  GlorianaTooltip(label) { GlorianaIconButton(Res.drawable.ic_swap_vert, label, reorder.onStart) }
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
internal fun ReorderHint(withKeys: Boolean, inset: Dp, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Row(
    modifier.fillMaxWidth().padding(horizontal = inset, vertical = spacing.s8),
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
