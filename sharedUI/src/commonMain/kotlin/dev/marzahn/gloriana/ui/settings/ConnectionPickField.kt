package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.ui.chats.PickerItem
import dev.marzahn.gloriana.ui.chats.PickerKind
import dev.marzahn.gloriana.ui.chats.PickerRow
import dev.marzahn.gloriana.ui.chats.PickerRowDisplay
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.connections.hostOf
import dev.marzahn.gloriana.ui.picker.PickerCurrent
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerOptions
import dev.marzahn.gloriana.ui.picker.PickerText
import dev.marzahn.gloriana.ui.picker.SearchablePickerList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_forum
import dev.marzahn.gloriana.ui.resources.ic_hub
import dev.marzahn.gloriana.ui.resources.joined_by_dot
import dev.marzahn.gloriana.ui.resources.connection_pick_current_chat
import dev.marzahn.gloriana.ui.resources.connection_pick_current_chat_line
import dev.marzahn.gloriana.ui.resources.connection_pick_deleted_label
import dev.marzahn.gloriana.ui.resources.connection_pick_label
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val ChevronSize = 24.dp

private class ConnectionPickOption(
  val key: String,
  val connection: ConnectionPick,
  val icon: DrawableResource,
  val display: PickerRowDisplay,
)

internal fun observeConnectionPickerItems(
  connections: ConnectionRepository,
  connectionLookup: ConnectionLookup,
): Flow<List<PickerItem>> = combine(connections.connections(), connectionLookup.default(), ::Pair)
  .map { (all, defaultId) ->
    val markedDefaultId = all.markedDefaultId(defaultId, Connection::id) { it.fields.name }
    all.map { it.toPickerItem(markedDefaultId) }
  }

private suspend fun Connection.toPickerItem(markedDefaultId: Uuid?): PickerItem = PickerItem(
  id = id,
  name = fields.name,
  line = getString(Res.string.joined_by_dot, fields.model, hostOf(fields.baseUrl)),
  showDefaultMark = id == markedDefaultId,
)

@Composable
internal fun ConnectionPickField(
  selected: ConnectionPick,
  connections: List<PickerItem>,
  errorText: String?,
  onOpen: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val shape = GlorianaTheme.shapes.control
  val (icon, title, subtitle) = when (selected) {
    ConnectionPick.CurrentChat -> Triple(
      Res.drawable.ic_forum,
      stringResource(Res.string.connection_pick_current_chat),
      stringResource(Res.string.connection_pick_current_chat_line),
    )
    is ConnectionPick.Chosen -> {
      val item = connections.firstOrNull { it.id == selected.id }
      Triple(
        Res.drawable.ic_hub,
        item?.name ?: stringResource(Res.string.connection_pick_deleted_label),
        item?.line,
      )
    }
  }
  LabelledField(stringResource(Res.string.connection_pick_label), error = errorText) {
    Row(
      modifier
        .fillMaxWidth()
        .tappable(shape, onClick = onOpen)
        .padding(vertical = spacing.s6),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
      RowTile(icon, ListDensity.Screen)
      Column(Modifier.weight(1f)) {
        Text(title, style = type.bodyLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrEmpty()) {
          Text(
            subtitle,
            style = type.bodyMedium,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Icon(
        painterResource(Res.drawable.ic_chevron_right),
        null,
        Modifier.size(ChevronSize),
        tint = colors.textMuted,
      )
    }
  }
}

@Composable
internal fun ConnectionPickDialog(
  title: String,
  selected: ConnectionPick,
  connections: List<PickerItem>,
  onPick: (ConnectionPick) -> Unit,
  onDismiss: () -> Unit,
) {
  val kind = PickerKind.Connection
  val currentChat = ConnectionPickOption(
    key = "current-chat",
    connection = ConnectionPick.CurrentChat,
    icon = Res.drawable.ic_forum,
    display = PickerRowDisplay(
      name = stringResource(Res.string.connection_pick_current_chat),
      line = stringResource(Res.string.connection_pick_current_chat_line),
    ),
  )
  val items = connections.map { item ->
    ConnectionPickOption(
      key = item.id.toString(),
      connection = ConnectionPick.Chosen(item.id),
      icon = kind.icon,
      display = PickerRowDisplay(item.name, item.line, item.showDefaultMark),
    )
  }
  val options = PickerOptions(
    items = items,
    key = ConnectionPickOption::key,
    name = { it.display.name },
    line = { it.display.line },
    current = PickerCurrent(heading = null) { it.connection == selected },
    leading = currentChat,
  )
  val text = PickerText(search = kind.search, allHeading = kind.all, noMatch = kind.noMatch)
  PickerDialog(onDismiss) { frame ->
    PickerHeader(title, frame.exit, onDismiss)
    SearchablePickerList(options, text) { match, current ->
      val choice = match.item
      PickerRow(choice.display, match.inName, match.inLine, choice.icon, current) { onPick(choice.connection) }
    }
  }
}
