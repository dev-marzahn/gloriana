package dev.marzahn.gloriana.ui.presets

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.MoveDirection
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.canMove
import dev.marzahn.gloriana.logic.presets.placeOf
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.FieldNote
import dev.marzahn.gloriana.ui.components.FocusWhenAsked
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.GlorianaRadioButton
import dev.marzahn.gloriana.ui.components.GlorianaSwitch
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.FieldRule
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.ReadField
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.components.SettingRow
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.TypedField
import dev.marzahn.gloriana.ui.components.UnsavedEdits
import dev.marzahn.gloriana.ui.components.rememberTypedField
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.depth
import dev.marzahn.gloriana.ui.resources.depth_error
import dev.marzahn.gloriana.ui.resources.depth_hint
import dev.marzahn.gloriana.ui.resources.entry_filled_hint
import dev.marzahn.gloriana.ui.resources.entry_filled_text
import dev.marzahn.gloriana.ui.resources.entry_how_sent
import dev.marzahn.gloriana.ui.resources.entry_in_chat_hint
import dev.marzahn.gloriana.ui.resources.entry_in_chat_title
import dev.marzahn.gloriana.ui.resources.entry_in_order_hint
import dev.marzahn.gloriana.ui.resources.entry_in_order_title
import dev.marzahn.gloriana.ui.resources.entry_macros_hint
import dev.marzahn.gloriana.ui.resources.entry_name
import dev.marzahn.gloriana.ui.resources.entry_name_error
import dev.marzahn.gloriana.ui.resources.entry_of
import dev.marzahn.gloriana.ui.resources.entry_on
import dev.marzahn.gloriana.ui.resources.entry_on_hint
import dev.marzahn.gloriana.ui.resources.entry_role
import dev.marzahn.gloriana.ui.resources.entry_text
import dev.marzahn.gloriana.ui.resources.entry_where
import dev.marzahn.gloriana.ui.resources.ic_arrow_downward
import dev.marzahn.gloriana.ui.resources.ic_arrow_upward
import dev.marzahn.gloriana.ui.resources.ic_auto_awesome
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_notes
import dev.marzahn.gloriana.ui.resources.ic_send_20
import dev.marzahn.gloriana.ui.resources.move_down
import dev.marzahn.gloriana.ui.resources.move_up
import dev.marzahn.gloriana.ui.resources.preset_entry_more
import dev.marzahn.gloriana.ui.resources.preset_entry_unnamed
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private const val TEXT_MIN_LINES = 5
private val DepthFieldWidth = 120.dp
private val RadioIndent = 56.dp
private val FilledIconSize = 20.dp
private val SkeletonLine = 180.dp

private fun PresetContent.inChatDepth(entryId: Uuid): Int? =
  when (val placement = entries.firstOrNull { it.id == entryId }?.placement) {
    null, EntryPlacement.Relative -> null
    is EntryPlacement.InChat -> placement.depth
  }

private fun PresetPageState.Shown.lastInChatDepth(entryId: Uuid): Int =
  content.inChatDepth(entryId) ?: unsaved.baseline.content.inChatDepth(entryId) ?: 0

@Composable
fun PresetEntryScreen(route: PresetEntryRoute, modifier: Modifier = Modifier) {
  val viewModel = rememberPresetPage(route)
  val navigator = LocalShellNavigator.current
  val state by viewModel.state.collectAsStateWithLifecycle()
  val page = state as? PresetPageState.Shown
  val entry = page?.entry(route.entryId)
  val lastInChatDepth = page?.lastInChatDepth(route.entryId) ?: 0
  val edits = if (page?.session?.unsaved == null) UnsavedEdits.Dropped else UnsavedEdits.Held
  val depth = rememberTypedField(route, FieldRule.RequiredNumber, lastInChatDepth, edits)
  val name = rememberTypedField(route, FieldRule.RequiredName, entry?.name.orEmpty(), edits) {
    viewModel.entryNow(route.entryId)?.name
  }
  var entryText by rememberDraftText(
    route,
    entry?.text.orEmpty(),
    draftNow = { viewModel.entryNow(route.entryId)?.text },
  )
  val fields = remember(depth, name) { PresetEntryFields(depth, name) }
  val checkFields = { entry?.let(fields::check) ?: true }
  val leave = { if (checkFields()) navigator.pop(route.from.destination) }
  NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = entry?.let(fields::anyBad) == true,
    onBackCompleted = { checkFields() },
  )
  DetailPage(PageBack(page?.displayName().orEmpty(), leave, BackButtonShown.OnEveryWidth), modifier) {
    if (page == null || entry == null) {
      Skeleton { SkeletonBlock(Modifier.size(width = SkeletonLine, height = GlorianaTheme.spacing.s20)) }
    } else {
      EntryPage(
        page,
        entry,
        fields,
        lastInChatDepth,
        entryText,
        onText = {
          entryText = it
          viewModel.on(PresetIntent.SetEntryText(entry.id, it))
        },
        onIntent = viewModel::on,
      )
    }
  }
}

@Composable
private fun EntryPage(
  page: PresetPageState.Shown,
  entry: PresetEntry,
  fields: PresetEntryFields,
  lastInChatDepth: Int,
  entryText: String,
  onText: (String) -> Unit,
  onIntent: (PresetIntent) -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val place = page.content.rows.placeOf(entry.id)
  val storedName = if (page is PresetPageState.Shown.Stored) page.storedEntry(entry.id)?.name.orEmpty() else ""
  val title = if (entry.filledByApp) entry.name else fields.name.text.trim().ifEmpty { storedName }
  Column(modifier) {
    DetailHeader(
      name = PageName.of(title, stringResource(Res.string.preset_entry_unnamed)),
      meta = {
        place?.let {
          Text(
            stringResource(Res.string.entry_of, it.position, it.of, page.displayName()),
            style = GlorianaTheme.type.material.bodyMedium,
            color = GlorianaTheme.colors.textMuted,
          )
        }
      },
      actions = {
        if (entry.isDeletable) {
          GlorianaMoreMenu(
            stringResource(Res.string.preset_entry_more),
            listOf(
              MenuItem(
                stringResource(Res.string.delete),
                Res.drawable.ic_delete,
                onClick = { onIntent(PresetIntent.DeleteEntry(entry.id)) },
              ),
            ),
          )
        }
      },
    )
    EntryActions(page, entry, { fields.check(entry) }, onIntent)
    SaveNote(page)
    HowItsSent(
      entry,
      fields.depth,
      onDepth = { text ->
        val read = fields.depth.typed(text)
        if (read is ReadField.Value) {
          onIntent(PresetIntent.SetPlacement(entry.id, EntryPlacement.InChat(read.value)))
        }
      },
      inChatDepth = { fields.depth.value ?: lastInChatDepth },
      onIntent = onIntent,
    )
    TextPanel(
      entry,
      fields.name,
      onName = { text ->
        val read = fields.name.typed(text)
        if (read is ReadField.Value) onIntent(PresetIntent.SetEntryName(entry.id, read.value))
      },
      entryText,
      onText,
      Modifier.padding(top = spacing.s24),
    )
  }
}

@Composable
private fun EntryActions(
  page: PresetPageState.Shown,
  entry: PresetEntry,
  checkFields: () -> Boolean,
  onIntent: (PresetIntent) -> Unit,
) {
  val rows = page.content.rows
  val spacing = GlorianaTheme.spacing
  Row(
    Modifier.padding(top = spacing.s16, bottom = spacing.s8),
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    PresetSaveButton(page, onIntent, beforeSave = checkFields)
    GlorianaButton(
      stringResource(Res.string.move_up),
      { onIntent(PresetIntent.Move(entry.id, MoveDirection.Up)) },
      icon = Res.drawable.ic_arrow_upward,
      enabled = rows.canMove(entry.id, MoveDirection.Up),
    )
    GlorianaButton(
      stringResource(Res.string.move_down),
      { onIntent(PresetIntent.Move(entry.id, MoveDirection.Down)) },
      icon = Res.drawable.ic_arrow_downward,
      enabled = rows.canMove(entry.id, MoveDirection.Down),
    )
  }
}

@Composable
private fun HowItsSent(
  entry: PresetEntry,
  depth: TypedField<Int>,
  onDepth: (String) -> Unit,
  inChatDepth: () -> Int,
  onIntent: (PresetIntent) -> Unit,
) {
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val placeable = !entry.filledByApp
  val roles = EntryRole.entries.map { Segment(it, stringResource(it.label)) }
  Panel(
    Res.drawable.ic_send_20,
    stringResource(Res.string.entry_how_sent),
    listOf(
      {
        val onHint = AnnotatedString(stringResource(Res.string.entry_on_hint))
        SettingRow(stringResource(Res.string.entry_on), onHint, null) {
          GlorianaSwitch(entry.enabled, { onIntent(PresetIntent.SetOn(entry.id, it)) })
        }
      },
      {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
          Text(stringResource(Res.string.entry_role), style = type.bodyLarge, color = colors.text)
          SegmentedControl(
            roles,
            entry.role,
            { onIntent(PresetIntent.SetRole(entry.id, it)) },
            width = SegmentWidth.Filling,
            enabled = placeable,
          )
          if (!placeable) FieldNote(AnnotatedString(stringResource(Res.string.entry_filled_hint)), null)
        }
      },
      {
        Column(Modifier.animateContentSize(GlorianaTheme.motion.standard.tween())) {
          Text(stringResource(Res.string.entry_where), style = type.bodyLarge, color = colors.text)
          PlacementChoice(
            stringResource(Res.string.entry_in_order_title),
            stringResource(Res.string.entry_in_order_hint),
            selected = entry.placement == EntryPlacement.Relative,
            enabled = placeable,
          ) { onIntent(PresetIntent.SetPlacement(entry.id, EntryPlacement.Relative)) }
          PlacementChoice(
            stringResource(Res.string.entry_in_chat_title),
            stringResource(Res.string.entry_in_chat_hint),
            selected = entry.placement is EntryPlacement.InChat,
            enabled = placeable,
          ) { onIntent(PresetIntent.SetPlacement(entry.id, EntryPlacement.InChat(inChatDepth()))) }
          if (entry.placement is EntryPlacement.InChat) DepthField(depth, onDepth, placeable)
        }
      },
    ),
  )
}

@Composable
private fun PlacementChoice(title: String, hint: String, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
  val spacing = GlorianaTheme.spacing
  Row(
    Modifier.fillMaxWidth().tappable(GlorianaTheme.shapes.control, enabled = enabled, onClick = onSelect),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    GlorianaRadioButton(selected, null, enabled = enabled)
    Column {
      Text(title, style = GlorianaTheme.type.material.bodyLarge, color = GlorianaTheme.colors.text)
      FieldNote(AnnotatedString(hint), null)
    }
  }
}

@Composable
private fun DepthField(depth: TypedField<Int>, onDepth: (String) -> Unit, enabled: Boolean) {
  val spacing = GlorianaTheme.spacing
  val error = if (depth.showsError) stringResource(Res.string.depth_error) else null
  FocusWhenAsked(depth)
  Column(
    Modifier.padding(start = RadioIndent, top = spacing.s8),
    verticalArrangement = Arrangement.spacedBy(spacing.s6),
  ) {
    Text(
      stringResource(Res.string.depth),
      style = GlorianaTheme.type.material.labelMedium,
      color = GlorianaTheme.colors.textSubtle,
    )
    GlorianaTextField(
      depth.text,
      onDepth,
      Modifier.width(DepthFieldWidth).focusRequester(depth.focus),
      enabled = enabled,
      error = error,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    FieldNote(hint = AnnotatedString(stringResource(Res.string.depth_hint)), error = error)
  }
}

@Composable
private fun TextPanel(
  entry: PresetEntry,
  name: TypedField<String>,
  onName: (String) -> Unit,
  entryText: String,
  onText: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type
  val spacing = GlorianaTheme.spacing
  val rows: List<@Composable () -> Unit> = if (entry.filledByApp) {
    listOf(
      {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s10)) {
          Icon(
            painterResource(Res.drawable.ic_auto_awesome),
            null,
            Modifier.size(FilledIconSize),
            tint = colors.textMuted,
          )
          Text(
            stringResource(Res.string.entry_filled_text, entry.filledWithText()),
            style = type.material.bodyMedium,
            color = colors.textMuted,
          )
        }
      },
    )
  } else {
    listOf(
      { EntryNameField(name, onName) },
      { EntryTextField(entryText, onText) },
    )
  }
  Panel(Res.drawable.ic_notes, stringResource(Res.string.entry_text), rows, modifier)
}

@Composable
private fun EntryNameField(name: TypedField<String>, onName: (String) -> Unit) {
  val error = if (name.showsError) stringResource(Res.string.entry_name_error) else null
  FocusWhenAsked(name)
  LabelledField(stringResource(Res.string.entry_name), error = error) {
    GlorianaTextField(
      name.text,
      onName,
      Modifier.fillMaxWidth().focusRequester(name.focus),
      error = error,
    )
  }
}

@Composable
private fun EntryTextField(text: String, onText: (String) -> Unit) {
  LabelledField(
    stringResource(Res.string.entry_text),
    hint = AnnotatedString(stringResource(Res.string.entry_macros_hint)),
  ) {
    GlorianaTextField(
      text,
      onText,
      Modifier.fillMaxWidth(),
      singleLine = false,
      minLines = TEXT_MIN_LINES,
      textStyle = GlorianaTheme.type.reading,
    )
  }
}
