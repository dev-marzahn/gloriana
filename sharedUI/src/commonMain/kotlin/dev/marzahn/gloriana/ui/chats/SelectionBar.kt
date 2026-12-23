package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.components.isCommandPressed
import dev.marzahn.gloriana.ui.components.isPress
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.ic_content_copy_20
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_visibility
import dev.marzahn.gloriana.ui.resources.ic_visibility_off
import dev.marzahn.gloriana.ui.resources.leave_selection
import dev.marzahn.gloriana.ui.resources.message_copy
import dev.marzahn.gloriana.ui.resources.message_hide
import dev.marzahn.gloriana.ui.resources.message_unhide
import dev.marzahn.gloriana.ui.resources.selected_count
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SelectionBar(
  selected: List<ShownMessage>,
  on: (MessageIntent) -> Unit,
  copy: (List<ShownMessage>) -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val actable = selected.filterNot { it.beingWritten }
  Row(
    modifier
      .fillMaxWidth()
      .height(chatHeaderHeight(GlorianaTheme.widthClass == WidthClass.Expanded))
      .padding(horizontal = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    GlorianaIconButton(Res.drawable.ic_close, stringResource(Res.string.leave_selection), {
      on(MessageIntent.LeaveSelection)
    })
    Text(
      pluralStringResource(Res.plurals.selected_count, selected.size, selected.size),
      Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
      style = GlorianaTheme.type.material.titleMedium,
      color = GlorianaTheme.colors.text,
      maxLines = 1,
    )
    if (actable.isNotEmpty()) BarButton(Res.drawable.ic_content_copy_20, Res.string.message_copy) { copy(actable) }
    if (actable.any { !it.hidden }) {
      BarButton(Res.drawable.ic_visibility_off, Res.string.message_hide) { on(MessageIntent.HideSelected(true)) }
    }
    if (actable.any { it.hidden }) {
      BarButton(Res.drawable.ic_visibility, Res.string.message_unhide) { on(MessageIntent.HideSelected(false)) }
    }
    BarButton(Res.drawable.ic_delete, Res.string.delete) { on(MessageIntent.AskToDeleteSelected) }
  }
}

@Composable
internal fun LeaveSelectionOnBack(selecting: Boolean, on: (MessageIntent) -> Unit) {
  NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = selecting,
    onBackCompleted = { on(MessageIntent.LeaveSelection) },
  )
}

internal fun Modifier.selectionKeys(selecting: Boolean, on: (MessageIntent) -> Unit): Modifier =
  if (!selecting) {
    this
  } else {
    onKeyEvent { event ->
      val intent = when {
        event.isPress(Key.Escape) -> MessageIntent.LeaveSelection
        event.isPress(Key.A) && event.isCommandPressed -> MessageIntent.SelectAll
        else -> null
      }
      intent?.let(on)
      intent != null
    }
  }

@Composable
private fun BarButton(icon: DrawableResource, label: StringResource, onClick: () -> Unit) {
  val text = stringResource(label)
  GlorianaTooltip(text) { GlorianaIconButton(icon, text, onClick) }
}
