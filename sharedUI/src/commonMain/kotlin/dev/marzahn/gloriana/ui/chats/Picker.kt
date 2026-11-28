package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.marzahn.gloriana.ui.components.ApplyDialogScrim
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.Scrim
import dev.marzahn.gloriana.ui.components.SearchField
import dev.marzahn.gloriana.ui.components.dialogProperties
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.ic_arrow_back
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.picker_back
import dev.marzahn.gloriana.ui.resources.picker_clear_search
import dev.marzahn.gloriana.ui.resources.picker_count
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.SheetStyle
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

enum class PickerExit { Back, Close }

private val PickerMaxWidth = 480.dp
private val PickerMaxHeight = 620.dp
private val PickerRowHeight = 64.dp

@Composable
fun PickerDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.(PickerExit) -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.panel
  val scrim = Scrim(colors.scrim, colors.scrimAlpha)
  val fullScreen = GlorianaTheme.widthClass.sheetStyle == SheetStyle.BottomSheet
  val properties = if (fullScreen) {
    DialogProperties(usePlatformDefaultWidth = false)
  } else {
    dialogProperties(scrim, dismissible = true)
  }
  val container = if (fullScreen) {
    Modifier
      .fillMaxSize()
      .background(colors.canvas)
      .windowInsetsPadding(ShellInsets.safeDrawingWithoutKeyboard)
      .imePadding()
  } else {
    Modifier
      .padding(spacing.s24)
      .widthIn(max = PickerMaxWidth)
      .fillMaxWidth()
      .heightIn(max = PickerMaxHeight)
      .fillMaxHeight()
      .lookShadow(GlorianaTheme.shadows.elevated, shape)
      .background(colors.raised, shape)
  }
  Dialog(onDismiss, properties) {
    if (!fullScreen) ApplyDialogScrim(scrim)
    Column(container) { content(if (fullScreen) PickerExit.Back else PickerExit.Close) }
  }
}

@Composable
fun PickerHeader(
  title: String,
  exit: PickerExit,
  onExit: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  Row(
    modifier.fillMaxWidth().padding(start = spacing.s8, end = spacing.s8, top = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    if (exit == PickerExit.Back) {
      GlorianaIconButton(Res.drawable.ic_arrow_back, stringResource(Res.string.picker_back), onExit)
    }
    Column(
      Modifier.weight(1f).padding(start = if (exit == PickerExit.Close) spacing.s16 else 0.dp, top = spacing.s8),
    ) {
      Text(title, style = type.titleLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (subtitle != null) Text(subtitle, style = type.bodyMedium, color = colors.textMuted, maxLines = 1)
    }
    if (exit == PickerExit.Close) {
      GlorianaIconButton(Res.drawable.ic_close, stringResource(Res.string.close), onExit)
    }
  }
}

@Composable
fun PickerSearchField(
  query: String,
  onQueryChange: (String) -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
) {
  val focus = remember { FocusRequester() }
  val spacing = GlorianaTheme.spacing
  SearchField(
    query,
    onQueryChange,
    placeholder,
    modifier.fillMaxWidth().padding(horizontal = spacing.s16, vertical = spacing.s12).focusRequester(focus),
  )
  val focusOnOpen = GlorianaTheme.widthClass == WidthClass.Expanded
  LaunchedEffect(Unit) { if (focusOnOpen) focus.requestFocus() }
}

class PickerChoices(
  val kind: PickerKind,
  val items: List<PickerItem>,
  val currentId: Uuid?,
  val currentHeading: StringResource,
)

@Composable
fun ColumnScope.ChoicePicker(
  choices: PickerChoices,
  exit: PickerExit,
  onPick: (Uuid) -> Unit,
  onExit: () -> Unit,
  modifier: Modifier = Modifier,
  title: String = stringResource(choices.kind.title),
  subtitle: String? = null,
) {
  val kind = choices.kind
  var query by rememberSaveable { mutableStateOf("") }
  PickerHeader(title, exit, onExit, subtitle = subtitle)
  PickerSearchField(query, { query = it }, pluralStringResource(kind.search, choices.items.size, choices.items.size))
  val list = pickerList(choices.items, choices.currentId, query)
  val spacing = GlorianaTheme.spacing
  LazyColumn(
    modifier.weight(1f).fillMaxWidth(),
    contentPadding = PaddingValues(start = spacing.s8, end = spacing.s8, bottom = spacing.s16),
  ) {
    when (list) {
      is PickerList.Browsing -> browsingRows(list, choices, onPick)
      is PickerList.Searching -> searchRows(list, choices, onPick) { query = "" }
    }
  }
}

private fun LazyListScope.browsingRows(list: PickerList.Browsing, choices: PickerChoices, onPick: (Uuid) -> Unit) {
  val current = list.current
  if (current != null) {
    item(key = "current-heading") { GroupLabel(stringResource(choices.currentHeading)) }
    item(key = "current") { PickerRow(PickerMatch(current, null, null), choices.kind, true, onPick) }
  }
  item(key = "all-heading") { GroupLabel(stringResource(choices.kind.all, list.total)) }
  items(list.all, key = { "all-${it.id}" }) { item ->
    PickerRow(PickerMatch(item, null, null), choices.kind, item.id == choices.currentId, onPick)
  }
}

private fun LazyListScope.searchRows(
  list: PickerList.Searching,
  choices: PickerChoices,
  onPick: (Uuid) -> Unit,
  onClear: () -> Unit,
) {
  if (list.matches.isEmpty()) {
    item(key = "no-match") { PickerNoMatch(stringResource(choices.kind.noMatch, list.query), onClear) }
    return
  }
  item(key = "count") { GroupLabel(stringResource(Res.string.picker_count, list.matches.size, list.total)) }
  items(list.matches, key = { "match-${it.item.id}" }) { match ->
    PickerRow(match, choices.kind, match.item.id == choices.currentId, onPick)
  }
}

@Composable
fun PickerNoMatch(text: String, onClear: () -> Unit, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Column(
    modifier.fillMaxWidth().padding(spacing.s24),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Text(text, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
    GlorianaButton(stringResource(Res.string.picker_clear_search), onClear, kind = ButtonKind.Ghost)
  }
}

@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Text(
    text,
    modifier.padding(start = spacing.s12, top = spacing.s14, bottom = spacing.s6),
    style = GlorianaTheme.type.material.labelLarge,
    color = GlorianaTheme.colors.textSubtle,
  )
}

@Composable
private fun PickerRow(match: PickerMatch, kind: PickerKind, current: Boolean, onPick: (Uuid) -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val shape = GlorianaTheme.shapes.control
  val item = match.item
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(shape) { onPick(item.id) }
      .background(if (current) colors.accentSoft else Color.Transparent, shape)
      .border(1.dp, if (current) colors.accentRing else Color.Transparent, shape)
      .heightIn(min = PickerRowHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    RowTile(kind.icon, ListDensity.Screen)
    Column(Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
        Text(
          highlighted(item.name, match.inName),
          Modifier.weight(1f, fill = false),
          style = type.titleMedium,
          color = colors.text,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        DefaultMark(item.isDefault)
      }
      val line = item.line
      if (!line.isNullOrEmpty()) {
        Text(
          highlighted(line, match.inLine),
          style = type.bodyMedium,
          color = colors.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (current) Icon(painterResource(Res.drawable.ic_check_20), null, tint = colors.accentText)
  }
}

@Composable
fun highlighted(text: String, match: IntRange?): AnnotatedString {
  val accent = GlorianaTheme.colors.accentText
  return buildAnnotatedString {
    if (match == null) {
      append(text)
      return@buildAnnotatedString
    }
    append(text.substring(0, match.first))
    withStyle(SpanStyle(color = accent, fontWeight = FontWeight.W600)) { append(text.substring(match)) }
    append(text.substring(match.last + 1))
  }
}
