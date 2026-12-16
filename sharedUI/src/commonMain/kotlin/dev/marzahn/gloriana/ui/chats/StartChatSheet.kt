package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.chat.Greeting
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.SheetButtons
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.ic_add_comment_20
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_waving_hand
import dev.marzahn.gloriana.ui.resources.message_copied
import dev.marzahn.gloriana.ui.resources.picker_picked
import dev.marzahn.gloriana.ui.resources.start_chat_alternate
import dev.marzahn.gloriana.ui.resources.start_chat_first_greeting
import dev.marzahn.gloriana.ui.resources.start_chat_greeting
import dev.marzahn.gloriana.ui.resources.start_chat_line
import dev.marzahn.gloriana.ui.resources.start_chat_line_alternates
import dev.marzahn.gloriana.ui.resources.start_chat_line_empty
import dev.marzahn.gloriana.ui.resources.start_chat_not_set
import dev.marzahn.gloriana.ui.resources.start_chat_not_set_line
import dev.marzahn.gloriana.ui.resources.start_chat_start
import dev.marzahn.gloriana.ui.resources.start_chat_starting
import dev.marzahn.gloriana.ui.resources.start_chat_title
import dev.marzahn.gloriana.ui.resources.start_note_connection_unset
import dev.marzahn.gloriana.ui.resources.start_note_default_again
import dev.marzahn.gloriana.ui.resources.start_note_failed
import dev.marzahn.gloriana.ui.resources.start_note_failed_detail
import dev.marzahn.gloriana.ui.resources.start_note_picked_gone
import dev.marzahn.gloriana.ui.resources.start_note_storage_full
import dev.marzahn.gloriana.ui.resources.start_note_storage_full_detail
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

private val StartRowHeight = 64.dp
private val ChevronSize = 20.dp
private const val PICKER_LINE_MAX_LINES = 2

class StartChatActions(
  val onPickerOpen: (StartPicker) -> Unit,
  val onStart: () -> Unit,
  val onCancel: () -> Unit,
)

sealed interface StartPicker {
  data class Of(val kind: PickerKind) : StartPicker

  data object Greetings : StartPicker
}

@Composable
fun StartChatSheet(characterId: Uuid, onDismiss: () -> Unit, onChatOpen: () -> Unit) {
  val viewModel: StartChatViewModel = koinViewModel(key = "start-chat-$characterId")
  val navigator = LocalShellNavigator.current
  val dismiss by rememberUpdatedState(onDismiss)
  val chatOpens by rememberUpdatedState(onChatOpen)
  LaunchedEffect(characterId) { viewModel.open(characterId) }
  LaunchedEffect(viewModel) {
    viewModel.outcome.collect { outcome ->
      when (outcome) {
        is StartOutcome.Started -> {
          chatOpens()
          navigator.openChat(outcome.chatId)
        }
        StartOutcome.Closed -> dismiss()
      }
    }
  }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val ready = when (val shown = state) {
    is StartChatState.Ready -> shown
    StartChatState.Loading -> return
  }
  var picker by remember { mutableStateOf<StartPicker?>(null) }
  val onCopyLink = rememberLinkCopyNotice()
  val actions = StartChatActions(onPickerOpen = { picker = it }, onStart = viewModel::start, onCancel = onDismiss)
  GlorianaSheet(onDismiss, dismissible = !ready.starting) { StartChatContent(ready, actions) }
  when (val open = picker) {
    null -> Unit
    StartPicker.Greetings -> GreetingPickerDialog(
      ready.character,
      ready.picks.greeting,
      onPick = {
        viewModel.pickGreeting(it)
        picker = null
      },
      onDismiss = { picker = null },
      onCopyLink = onCopyLink,
    )
    is StartPicker.Of -> PickerDialog({ picker = null }) { frame ->
      val choices = PickerChoices(
        open.kind,
        ready.lists.of(open.kind),
        ready.picks.ids[open.kind],
        Res.string.picker_picked,
      )
      ChoicePicker(
        choices,
        frame.exit,
        onPick = {
          viewModel.pick(open.kind, it)
          picker = null
        },
        onExit = { picker = null },
      )
    }
  }
}

@Composable
private fun rememberLinkCopyNotice(): () -> Unit {
  val messages: AppMessages = org.koin.compose.koinInject()
  val scope = rememberCoroutineScope()
  return {
    if (!copyShowsItsOwnConfirmation) {
      scope.launch { messages.show(AppMessage(getString(Res.string.message_copied))) }
    }
  }
}

@Composable
internal fun ColumnScope.StartChatContent(ready: StartChatState.Ready, actions: StartChatActions) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val character = ready.character
  Text(stringResource(Res.string.start_chat_title, character.name), style = type.headlineSmall, color = colors.text)
  Text(
    sheetLine(character),
    Modifier.padding(top = spacing.s8),
    style = type.bodyMedium,
    color = colors.textMuted,
  )
  ready.note?.let { StartNoteCard(it, Modifier.padding(top = spacing.s16)) }
  Column(Modifier.padding(top = spacing.s16), verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
    if (character.hasAlternates) GreetingRow(character, ready.picks.greeting, ready.starting, actions)
    PickerKind.entries.forEach { kind ->
      ChoiceRow(kind, ready.lists.picked(kind, ready.picks.ids), ready.starting, actions)
    }
  }
  SheetButtons(Modifier.padding(top = spacing.s24)) { buttonModifier ->
    GlorianaButton(
      stringResource(Res.string.cancel),
      actions.onCancel,
      buttonModifier,
      kind = ButtonKind.Ghost,
      enabled = !ready.starting,
    )
    GlorianaButton(
      stringResource(if (ready.starting) Res.string.start_chat_starting else Res.string.start_chat_start),
      actions.onStart,
      buttonModifier,
      kind = ButtonKind.Primary,
      icon = Res.drawable.ic_add_comment_20,
      enabled = ready.canStart,
    )
  }
}

@Composable
private fun sheetLine(character: StartCharacter): String = when {
  character.hasAlternates -> stringResource(Res.string.start_chat_line_alternates)
  character.hasGreeting -> stringResource(Res.string.start_chat_line, character.name)
  else -> stringResource(Res.string.start_chat_line_empty, character.name)
}

@Composable
private fun GreetingRow(character: StartCharacter, greeting: Greeting, starting: Boolean, actions: StartChatActions) {
  StartRow(
    icon = Res.drawable.ic_waving_hand,
    kind = stringResource(Res.string.start_chat_greeting),
    value = greetingName(greeting),
    line = character.greetings.getOrNull(greeting.position).orEmpty(),
    enabled = !starting,
    onClick = { actions.onPickerOpen(StartPicker.Greetings) },
    lineMaxLines = 1,
  )
}

@Composable
private fun ChoiceRow(
  kind: PickerKind,
  picked: PickerItem?,
  starting: Boolean,
  actions: StartChatActions,
) {
  val unset = picked == null && kind == PickerKind.Connection
  StartRow(
    icon = kind.icon,
    kind = stringResource(kind.title),
    value = picked?.name ?: stringResource(Res.string.start_chat_not_set),
    line = if (unset) stringResource(Res.string.start_chat_not_set_line) else picked?.line,
    enabled = !starting,
    onClick = { actions.onPickerOpen(StartPicker.Of(kind)) },
    showDefaultMark = picked?.showDefaultMark == true,
    valueMuted = picked == null,
  )
}

@Composable
private fun StartRow(
  icon: DrawableResource,
  kind: String,
  value: String,
  line: String?,
  enabled: Boolean,
  onClick: () -> Unit,
  lineMaxLines: Int = PICKER_LINE_MAX_LINES,
  showDefaultMark: Boolean = false,
  valueMuted: Boolean = false,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(GlorianaTheme.shapes.control, enabled = enabled, onClick = onClick)
      .heightIn(min = StartRowHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    RowTile(icon, ListDensity.Screen)
    Column(Modifier.weight(1f)) {
      Text(kind, style = type.labelMedium, color = colors.textSubtle)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
        Text(
          value,
          Modifier.weight(1f, fill = false),
          style = type.bodyLarge,
          color = if (valueMuted) colors.textSubtle else colors.text,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        DefaultMark(showDefaultMark)
      }
      if (!line.isNullOrBlank()) {
        Text(
          line,
          style = type.bodyMedium,
          color = colors.textMuted,
          maxLines = lineMaxLines,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    Icon(painterResource(Res.drawable.ic_chevron_right), null, Modifier.size(ChevronSize), tint = colors.textSubtle)
  }
}

@Composable
private fun StartNoteCard(note: StartNote, modifier: Modifier = Modifier) {
  val text = when (note) {
    is StartNote.PickedGone -> boldThenPlain(
      stringResource(Res.string.start_note_picked_gone, note.name),
      if (note.defaultPicked) {
        stringResource(Res.string.start_note_default_again, stringResource(note.kind.title))
      } else {
        stringResource(Res.string.start_note_connection_unset)
      },
    )
    StartNote.StorageFull -> boldThenPlain(
      stringResource(Res.string.start_note_storage_full),
      stringResource(Res.string.start_note_storage_full_detail),
    )
    StartNote.Failed -> boldThenPlain(
      stringResource(Res.string.start_note_failed),
      stringResource(Res.string.start_note_failed_detail),
    )
  }
  NoteCard(modifier) { NoteLine(text) }
}

@Composable
fun greetingName(greeting: Greeting): String = when (greeting) {
  Greeting.First -> stringResource(Res.string.start_chat_first_greeting)
  is Greeting.Alternate -> stringResource(Res.string.start_chat_alternate, greeting.position)
}

val Greeting.position: Int
  get() = when (this) {
    Greeting.First -> 0
    is Greeting.Alternate -> index + 1
  }

fun greetingAt(position: Int): Greeting = if (position == 0) Greeting.First else Greeting.Alternate(position - 1)
