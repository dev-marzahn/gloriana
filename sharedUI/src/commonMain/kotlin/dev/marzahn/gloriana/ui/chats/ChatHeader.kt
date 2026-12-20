package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.Edge
import dev.marzahn.gloriana.ui.components.EdgeAlignment
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaIconToggle
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.sharedName
import dev.marzahn.gloriana.ui.navigation.sharedPicture
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_back
import dev.marzahn.gloriana.ui.resources.chat_character_deleted
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.ic_arrow_back_tight
import dev.marzahn.gloriana.ui.resources.ic_right_panel_close_tight
import dev.marzahn.gloriana.ui.resources.ic_right_panel_open_tight
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val HeaderHeight = 48.dp
private val HeaderHeightExpanded = 56.dp

internal fun chatHeaderHeight(expanded: Boolean) = if (expanded) HeaderHeightExpanded else HeaderHeight
private val AvatarSide = 40.dp
private val AvatarSideExpanded = 36.dp

class HeaderActions(
  val onBack: () -> Unit,
  val onTogglePanel: (standing: Boolean, opens: Boolean) -> Unit,
)

class HeaderPanel(val standing: Boolean, val standingOpen: Boolean)

private class ShownHeader(
  val id: Uuid,
  val picture: ChatRowPicture,
  val title: String,
  val subtitle: String?,
  val showPanelToggle: Boolean,
)

@Composable
private fun ChatPageState.shownHeader(): ShownHeader? = when (this) {
  is ChatPageState.Shown -> ShownHeader(
    id = page.chat.id,
    picture = page.speaker.picture,
    title = page.chat.title,
    subtitle = if (page.canGoOn) page.characterNameUnderTitle else stringResource(Res.string.chat_character_deleted),
    showPanelToggle = true,
  )
  is ChatPageState.Loading -> header?.let {
    ShownHeader(it.id, it.picture, it.title, subtitle = null, showPanelToggle = false)
  }
  ChatPageState.CouldNotLoad, ChatPageState.Gone -> null
}

@Composable
internal fun ChatHeader(
  state: ChatPageState,
  panel: HeaderPanel,
  actions: HeaderActions,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val expanded = GlorianaTheme.widthClass == WidthClass.Expanded
  val showsBack = GlorianaTheme.widthClass.navigation != Navigation.Workbench
  Row(
    modifier
      .fillMaxWidth()
      .height(chatHeaderHeight(expanded))
      .padding(start = if (showsBack) 0.dp else GlorianaTheme.gutter),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    if (showsBack) {
      GlorianaIconButton(
        Res.drawable.ic_arrow_back_tight,
        stringResource(Res.string.chat_back),
        actions.onBack,
        edge = EdgeAlignment(Edge.Start, GlorianaTheme.gutter),
      )
    }
    val shown = state.shownHeader()
    if (shown == null) {
      Spacer(Modifier.weight(1f))
      return@Row
    }
    val shared = SharedItem.chat(shown.id)
    ChatAvatar(shown.picture, if (expanded) AvatarSideExpanded else AvatarSide, Modifier.sharedPicture(shared))
    HeaderTitle(shown.title, shown.subtitle, expanded, shared, Modifier.weight(1f))
    if (shown.showPanelToggle) PanelToggle(panel, actions)
  }
}

@Composable
private fun HeaderTitle(
  title: String,
  subtitle: String?,
  expanded: Boolean,
  shared: SharedItem,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Column(modifier) {
    Text(
      title,
      Modifier.sharedName(shared),
      style = if (expanded) type.titleLarge else type.titleMedium,
      color = colors.text,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (subtitle != null) {
      Text(subtitle, style = type.labelSmall, color = colors.textSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun PanelToggle(panel: HeaderPanel, actions: HeaderActions) {
  val open = panel.standingOpen
  GlorianaIconToggle(
    if (open) Res.drawable.ic_right_panel_close_tight else Res.drawable.ic_right_panel_open_tight,
    stringResource(Res.string.chat_settings),
    checked = open,
    onCheckedChange = { opens -> actions.onTogglePanel(panel.standing, opens) },
    edge = EdgeAlignment(Edge.End, GlorianaTheme.gutter),
  )
}
