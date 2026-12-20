package dev.marzahn.gloriana.ui.lorebooks.attach

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.RowDivider
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.attach_a_lorebook
import dev.marzahn.gloriana.ui.resources.chat_lorebook_not_attached
import dev.marzahn.gloriana.ui.resources.chat_lorebook_not_detached
import dev.marzahn.gloriana.ui.resources.chat_lorebook_nothing_changed
import dev.marzahn.gloriana.ui.resources.chat_lorebooks
import dev.marzahn.gloriana.ui.resources.chat_lorebooks_everywhere
import dev.marzahn.gloriana.ui.resources.chat_lorebooks_footer
import dev.marzahn.gloriana.ui.resources.chat_lorebooks_from
import dev.marzahn.gloriana.ui.resources.chat_lorebooks_from_persona
import dev.marzahn.gloriana.ui.resources.chat_lorebooks_line
import dev.marzahn.gloriana.ui.resources.chat_lorebooks_this_chat
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

class ChatLorebooksShown(val lorebooks: ChatLorebooks, val personaName: String)

class ChatLorebooksActions(
  val onBack: () -> Unit,
  val onAttach: () -> Unit,
  val onDetach: (Uuid) -> Unit,
  val onEdit: (Uuid) -> Unit,
)

@Composable
internal fun ColumnScope.ChatLorebooksPage(shown: ChatLorebooksShown, actions: ChatLorebooksActions) {
  val spacing = GlorianaTheme.spacing
  val lorebooks = shown.lorebooks
  PickerHeader(stringResource(Res.string.chat_lorebooks), PickerExit.Back, actions.onBack)
  Column(
    Modifier
      .weight(1f)
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(start = spacing.s16, end = spacing.s16, bottom = spacing.s16),
  ) {
    SubtleLine(stringResource(Res.string.chat_lorebooks_line))
    lorebooks.failure?.let { FailureNote(it) }
    ThisChatsGroup(lorebooks.thisChat, actions)
    lorebooks.fromCharacters.forEach { group ->
      ReadOnlyGroup(
        stringResource(Res.string.chat_lorebooks_from, group.characterName),
        group.lorebooks,
        actions.onEdit,
      )
    }
    ReadOnlyGroup(
      stringResource(Res.string.chat_lorebooks_from_persona, shown.personaName),
      lorebooks.fromPersona,
      actions.onEdit,
    )
    ReadOnlyGroup(stringResource(Res.string.chat_lorebooks_everywhere), lorebooks.everywhere, actions.onEdit)
    SubtleLine(stringResource(Res.string.chat_lorebooks_footer), Modifier.padding(top = spacing.s12))
  }
}

@Composable
private fun ThisChatsGroup(attached: List<LorebookItem>, actions: ChatLorebooksActions) {
  GroupLabel(stringResource(Res.string.chat_lorebooks_this_chat), GlorianaTheme.spacing.s12)
  PanelFrame {
    attached.forEach { lorebook ->
      FramedRow(lorebook, onEdit = { actions.onEdit(lorebook.id) }, onDetach = { actions.onDetach(lorebook.id) })
      RowDivider()
    }
    AddRow(
      stringResource(Res.string.attach_a_lorebook),
      actions.onAttach,
      AddRowSize.S,
      Modifier.padding(GlorianaTheme.spacing.s8),
    )
  }
}

@Composable
private fun ReadOnlyGroup(label: String, lorebooks: List<LorebookItem>, onEdit: (Uuid) -> Unit) {
  if (lorebooks.isEmpty()) return
  GroupLabel(label, GlorianaTheme.spacing.s12)
  PanelFrame {
    lorebooks.forEachIndexed { index, lorebook ->
      if (index > 0) RowDivider()
      FramedRow(lorebook, onEdit = { onEdit(lorebook.id) }, onDetach = null)
    }
  }
}

@Composable
private fun FramedRow(lorebook: LorebookItem, onEdit: () -> Unit, onDetach: (() -> Unit)?) {
  val spacing = GlorianaTheme.spacing
  Column(Modifier.padding(horizontal = spacing.s16, vertical = spacing.s12)) {
    ChatLorebookRow(lorebook, onEdit = onEdit, onDetach = onDetach)
  }
}

@Composable
private fun FailureNote(failure: LorebookChangeFailure) {
  val headline = when (failure.change) {
    LorebookChange.Attach -> Res.string.chat_lorebook_not_attached
    LorebookChange.Detach -> Res.string.chat_lorebook_not_detached
  }
  NoteCard(Modifier.padding(top = GlorianaTheme.spacing.s12)) {
    NoteLine(
      boldThenPlain(
        stringResource(headline, failure.lorebookName),
        stringResource(Res.string.chat_lorebook_nothing_changed),
      ),
    )
  }
}

@Composable
private fun SubtleLine(text: String, modifier: Modifier = Modifier) {
  Text(
    text,
    modifier.padding(horizontal = GlorianaTheme.spacing.s12),
    style = GlorianaTheme.type.material.bodySmall,
    color = GlorianaTheme.colors.textSubtle,
  )
}
