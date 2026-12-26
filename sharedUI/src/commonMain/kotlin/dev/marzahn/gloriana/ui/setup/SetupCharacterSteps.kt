package dev.marzahn.gloriana.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.characters.CharacterPicture
import dev.marzahn.gloriana.ui.characters.ImportStatusLine
import dev.marzahn.gloriana.ui.characters.RunningFile
import dev.marzahn.gloriana.ui.characters.characterMetaLine
import dev.marzahn.gloriana.ui.chats.GreetingCase
import dev.marzahn.gloriana.ui.components.GlorianaRadioButton
import dev.marzahn.gloriana.ui.components.InfoBox
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.MutedLine
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.SelectableRow
import dev.marzahn.gloriana.ui.files.FilePicker
import dev.marzahn.gloriana.ui.library.ImportNoteCard
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create_import
import dev.marzahn.gloriana.ui.resources.ic_add_comment_20
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_draft
import dev.marzahn.gloriana.ui.resources.ic_edit_20
import dev.marzahn.gloriana.ui.resources.ic_file_open_20
import dev.marzahn.gloriana.ui.resources.ic_info_20
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.import_background_refused
import dev.marzahn.gloriana.ui.resources.setup_bring_character
import dev.marzahn.gloriana.ui.resources.setup_character_done_one
import dev.marzahn.gloriana.ui.resources.setup_character_more
import dev.marzahn.gloriana.ui.resources.setup_character_text
import dev.marzahn.gloriana.ui.resources.setup_characters_done
import dev.marzahn.gloriana.ui.resources.setup_chat_as
import dev.marzahn.gloriana.ui.resources.setup_chat_as_no_connection
import dev.marzahn.gloriana.ui.resources.setup_chat_importing
import dev.marzahn.gloriana.ui.resources.setup_chat_no_character
import dev.marzahn.gloriana.ui.resources.setup_chat_no_character_info
import dev.marzahn.gloriana.ui.resources.setup_chat_no_connection
import dev.marzahn.gloriana.ui.resources.setup_chat_one
import dev.marzahn.gloriana.ui.resources.setup_chat_one_empty
import dev.marzahn.gloriana.ui.resources.setup_chat_one_pick
import dev.marzahn.gloriana.ui.resources.setup_chat_one_unreadable
import dev.marzahn.gloriana.ui.resources.setup_chat_several
import dev.marzahn.gloriana.ui.resources.setup_go_into_app
import dev.marzahn.gloriana.ui.resources.setup_start_chat
import dev.marzahn.gloriana.ui.resources.setup_write_character
import dev.marzahn.gloriana.ui.resources.start_chat
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlin.uuid.Uuid
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val RowTileSize = DpSize(36.dp, 48.dp)
private val SingleTileSize = DpSize(48.dp, 64.dp)
private val DraftIconSize = 20.dp

class CharacterStepActions(
  val picker: FilePicker,
  val onDismissNote: () -> Unit,
  val onWriteCharacter: () -> Unit,
)

private fun writeCharacterButton(onWrite: () -> Unit) =
  SetupPrimary.Button(Res.string.setup_write_character, Res.drawable.ic_edit_20, onClick = onWrite)

@Composable
internal fun CharacterStep(
  state: SetupState.Shown,
  onIntent: (SetupIntent) -> Unit,
  importing: CharacterStepActions,
  actions: SetupFrameActions,
) {
  val characters = state.library.characters.all
  val running = state.imports.running
  val primary = if (characters.isEmpty()) {
    SetupPrimary.Button(
      Res.string.create_import,
      Res.drawable.ic_file_open_20,
      enabled = running.isEmpty(),
      onClick = importing.picker::pick,
    )
  } else {
    nextButton({ onIntent(SetupIntent.Next) })
  }
  val secondary = if (characters.isEmpty()) {
    writeCharacterButton(importing.onWriteCharacter)
  } else {
    null
  }
  SetupFrame(SetupStep.Character, actions, primary, secondary = secondary) {
    SetupHeading(stringResource(Res.string.setup_bring_character), stringResource(Res.string.setup_character_text))
    state.imports.note?.let {
      ImportNoteCard(it, importing.picker::pick, importing.onDismissNote, importDisabled = false)
    }
    if (state.importRefused) {
      InfoBox(Res.drawable.ic_warning, Res.string.import_background_refused, liveRegion = LiveRegionMode.Polite)
    }
    if (running.isNotEmpty()) RunningPanel(running)
    if (characters.isNotEmpty()) {
      DoneLine(
        characters.singleOrNull()?.let { stringResource(Res.string.setup_character_done_one, it.name) }
          ?: pluralStringResource(Res.plurals.setup_characters_done, characters.size, characters.size),
      )
      PanelFrame { characters.forEach { CharacterRow(it) } }
      MutedLine(stringResource(Res.string.setup_character_more))
    }
  }
}

@Composable
internal fun FirstChatStep(
  state: SetupState.Shown,
  onIntent: (SetupIntent) -> Unit,
  onChatOpen: () -> Unit,
  actions: SetupFrameActions,
  onWriteCharacter: () -> Unit,
  onGoIntoApp: () -> Unit,
) {
  val library = state.library
  val picked = state.pickedCharacter
  val running = state.imports.running
  val noCharacter = state.noCharacter
  val primary = when {
    picked != null -> SetupPrimary.StartChat(picked.id, onChatOpen)
    running.isNotEmpty() -> SetupPrimary.Button(Res.string.start_chat, Res.drawable.ic_add_comment_20, false) {}
    else -> writeCharacterButton(onWriteCharacter)
  }
  val secondary = if (noCharacter) {
    SetupPrimary.Button(
      Res.string.setup_go_into_app,
      Res.drawable.ic_arrow_forward_20,
      onClick = onGoIntoApp,
    )
  } else {
    null
  }
  SetupFrame(SetupStep.FirstChat, actions, primary, secondary = secondary) {
    SetupHeading(stringResource(Res.string.setup_start_chat), firstChatLine(library.characters, running))
    val connection = library.connection
    if (noCharacter) {
      InfoCard(Res.drawable.ic_info_20) { MutedLine(stringResource(Res.string.setup_chat_no_character_info)) }
    }
    if (picked != null && connection == null) {
      InfoCard(Res.drawable.ic_info_20) { MutedLine(stringResource(Res.string.setup_chat_no_connection)) }
    }
    FirstChatCharacters(library.characters, running, picked) { onIntent(SetupIntent.Pick(it)) }
    if (picked != null) ChatAsLine(library.personaName.orEmpty(), connection)
  }
}

@Composable
private fun firstChatLine(characters: SetupCharacters, running: List<RunningFile>): String = when (characters) {
  is SetupCharacters.One -> when (val greeting = characters.greeting) {
    is OnlyCharactersGreeting.Read -> greetingLine(characters.character.name, greeting.case)
    OnlyCharactersGreeting.CardUnreadable ->
      stringResource(Res.string.setup_chat_one_unreadable, characters.character.name)
  }
  is SetupCharacters.Several -> stringResource(Res.string.setup_chat_several)
  SetupCharacters.None ->
    stringResource(if (running.isEmpty()) Res.string.setup_chat_no_character else Res.string.setup_chat_importing)
}

@Composable
private fun greetingLine(name: String, case: GreetingCase): String = when (case) {
  GreetingCase.PickOne -> stringResource(Res.string.setup_chat_one_pick)
  GreetingCase.FirstOnly -> stringResource(Res.string.setup_chat_one, name)
  GreetingCase.NoGreeting -> stringResource(Res.string.setup_chat_one_empty, name)
}

@Composable
private fun FirstChatCharacters(
  characters: SetupCharacters,
  running: List<RunningFile>,
  picked: SetupCharacter?,
  onPick: (Uuid) -> Unit,
) {
  when (characters) {
    is SetupCharacters.One -> PanelFrame { CharacterRow(characters.character, SingleTileSize) }
    is SetupCharacters.Several -> PanelFrame {
      characters.all.forEach { character ->
        CharacterRow(character, pick = CharacterPick(character.id == picked?.id) { onPick(character.id) })
      }
    }
    SetupCharacters.None -> if (running.isNotEmpty()) RunningPanel(running)
  }
}

@Composable
private fun ChatAsLine(persona: String, connection: SetupConnection?) {
  MutedLine(
    connection?.let { stringResource(Res.string.setup_chat_as, persona, it.name) }
      ?: stringResource(Res.string.setup_chat_as_no_connection, persona),
  )
}

@Composable
private fun RunningPanel(running: List<RunningFile>) {
  PanelFrame { running.forEach { RunningRow(it) } }
}

@Composable
private fun RunningRow(file: RunningFile) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  Row(
    Modifier.fillMaxWidth().padding(horizontal = spacing.s8, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Box(
      Modifier.size(RowTileSize).background(colors.surface2, GlorianaTheme.shapes.control),
      contentAlignment = Alignment.Center,
    ) {
      Icon(painterResource(Res.drawable.ic_draft), null, Modifier.size(DraftIconSize), tint = colors.textSubtle)
    }
    Column(Modifier.weight(1f)) {
      Text(file.name, style = type.titleSmall, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
      ImportStatusLine(file.status, onChoose = null)
    }
  }
}

private class CharacterPick(val selected: Boolean, val onPick: () -> Unit)

@Composable
private fun CharacterRow(character: SetupCharacter, tile: DpSize = RowTileSize, pick: CharacterPick? = null) {
  val row: @Composable (MutableInteractionSource?) -> Unit = { source ->
    ListRow(
      name = character.name,
      line = characterMetaLine(character.creator, character.version),
      onClick = null,
      avatar = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12),
        ) {
          pick?.let { GlorianaRadioButton(it.selected, onClick = null, interactionSource = source) }
          CharacterTile(character, tile)
        }
      },
    )
  }
  if (pick != null) {
    SelectableRow(pick.selected, pick.onPick) { source -> row(source) }
  } else {
    row(null)
  }
}

@Composable
private fun CharacterTile(character: SetupCharacter, size: DpSize) {
  CharacterPicture(
    character.id,
    character.name,
    character.avatarPath,
    Modifier.size(size).clip(GlorianaTheme.shapes.control),
  )
}
