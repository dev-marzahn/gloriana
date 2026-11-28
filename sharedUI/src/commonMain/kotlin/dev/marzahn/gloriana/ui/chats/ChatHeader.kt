package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_back
import dev.marzahn.gloriana.ui.resources.chat_character_deleted
import dev.marzahn.gloriana.ui.resources.chat_no_connection
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.ic_arrow_back
import dev.marzahn.gloriana.ui.resources.ic_hub_20
import dev.marzahn.gloriana.ui.resources.ic_right_panel_close
import dev.marzahn.gloriana.ui.resources.ic_right_panel_open
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.stringResource

private val HeaderHeight = 64.dp
private val HeaderHeightExpanded = 56.dp
private val AvatarSide = 40.dp
private val AvatarSideExpanded = 36.dp
private val ConnectionMaxWidth = 150.dp

class HeaderActions(
  val onBack: () -> Unit,
  val onConnection: (standing: Boolean) -> Unit,
  val onTogglePanel: (standing: Boolean, open: Boolean) -> Unit,
)

class HeaderPanel(val standing: Boolean, val standingOpen: Boolean)

@Composable
internal fun ChatHeader(
  state: ChatPageState,
  panel: HeaderPanel,
  actions: HeaderActions,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val expanded = GlorianaTheme.widthClass == WidthClass.Expanded
  Row(
    modifier
      .fillMaxWidth()
      .height(if (expanded) HeaderHeightExpanded else HeaderHeight)
      .padding(horizontal = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    if (GlorianaTheme.widthClass.navigation != Navigation.Workbench) {
      GlorianaIconButton(Res.drawable.ic_arrow_back, stringResource(Res.string.chat_back), actions.onBack)
    }
    val page = state.page
    if (page == null) {
      Spacer(Modifier.weight(1f))
      return@Row
    }
    ChatAvatar(page.speaker.picture, if (expanded) AvatarSideExpanded else AvatarSide)
    HeaderTitle(page, expanded, Modifier.weight(1f))
    if (page.canGoOn) {
      GlorianaButton(
        page.connection?.fields?.name ?: stringResource(Res.string.chat_no_connection),
        onClick = { actions.onConnection(panel.standing) },
        modifier = Modifier.widthIn(max = ConnectionMaxWidth),
        kind = ButtonKind.Ghost,
        icon = Res.drawable.ic_hub_20,
      )
    }
    PanelToggle(panel, actions)
  }
}

@Composable
private fun HeaderTitle(page: ChatPage, expanded: Boolean, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Column(modifier) {
    Text(
      page.title,
      style = if (expanded) type.titleLarge else type.titleMedium,
      color = colors.text,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (!page.canGoOn) {
      Text(stringResource(Res.string.chat_character_deleted), style = type.labelSmall, color = colors.textSubtle)
    }
  }
}

@Composable
private fun PanelToggle(panel: HeaderPanel, actions: HeaderActions) {
  val open = panel.standingOpen
  val toggle = Modifier.then(
    if (open) Modifier.background(GlorianaTheme.colors.accentSoft, GlorianaTheme.shapes.control) else Modifier,
  )
  GlorianaIconButton(
    if (open) Res.drawable.ic_right_panel_close else Res.drawable.ic_right_panel_open,
    stringResource(Res.string.chat_settings),
    { actions.onTogglePanel(panel.standing, open) },
    toggle,
  )
}
