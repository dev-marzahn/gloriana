package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.regexscripts.storage.ListedRegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetReads
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.ui.chats.ChatPage
import dev.marzahn.gloriana.ui.chats.ChatRegexPanelSlot
import dev.marzahn.gloriana.ui.chats.PanelRow
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.RowDivider
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.highlighted
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.lists.ColumnRowPlaces
import dev.marzahn.gloriana.ui.lists.ReorderHandle
import dev.marzahn.gloriana.ui.lists.ReorderNews
import dev.marzahn.gloriana.ui.lists.RowLift
import dev.marzahn.gloriana.ui.lists.RowMoves
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.ScrollWhileDragging
import dev.marzahn.gloriana.ui.lists.Step
import dev.marzahn.gloriana.ui.lists.shown
import dev.marzahn.gloriana.ui.lists.stepped
import dev.marzahn.gloriana.ui.lists.trackRow
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerMatch
import dev.marzahn.gloriana.ui.picker.PickerOptions
import dev.marzahn.gloriana.ui.picker.PickerText
import dev.marzahn.gloriana.ui.picker.SearchablePickerList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.attach_a_regex_set
import dev.marzahn.gloriana.ui.resources.chat_regex_load_error
import dev.marzahn.gloriana.ui.resources.chat_regex_not_attached
import dev.marzahn.gloriana.ui.resources.chat_regex_not_detached
import dev.marzahn.gloriana.ui.resources.chat_regex_not_reordered
import dev.marzahn.gloriana.ui.resources.chat_regex_nothing_changed
import dev.marzahn.gloriana.ui.resources.chat_regex_sets
import dev.marzahn.gloriana.ui.resources.chat_regex_sets_footer
import dev.marzahn.gloriana.ui.resources.chat_regex_sets_line
import dev.marzahn.gloriana.ui.resources.chat_regex_sets_none
import dev.marzahn.gloriana.ui.resources.detach_regex_set
import dev.marzahn.gloriana.ui.resources.edit_regex_set
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_close_20
import dev.marzahn.gloriana.ui.resources.ic_edit_20
import dev.marzahn.gloriana.ui.resources.ic_find_replace
import dev.marzahn.gloriana.ui.resources.regex_attach_picker_all
import dev.marzahn.gloriana.ui.resources.regex_attach_picker_empty
import dev.marzahn.gloriana.ui.resources.regex_attach_picker_no_match
import dev.marzahn.gloriana.ui.resources.regex_attach_picker_search
import dev.marzahn.gloriana.ui.resources.regex_attach_replacements_attached
import dev.marzahn.gloriana.ui.resources.regex_moved_chat_set
import dev.marzahn.gloriana.ui.resources.regex_set_replacements
import dev.marzahn.gloriana.ui.resources.regex_set_replacements_on
import dev.marzahn.gloriana.ui.text.movedToPlace
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val PickerRowHeight = 64.dp

private val RegexAttachPickerText = PickerText(
  search = Res.plurals.regex_attach_picker_search,
  allHeading = Res.string.regex_attach_picker_all,
  noMatch = Res.string.regex_attach_picker_no_match,
)

enum class ChatRegexChange { Attach, Detach, Reorder }

data class ChatRegexChangeFailure(
  val change: ChatRegexChange,
  val setName: String = "",
)

class ChatRegexSetEdits(
  private val repository: RegexSetRepository,
  private val scope: ApplicationScope,
) {
  private val failures = MutableStateFlow<Map<Uuid, ChatRegexChangeFailure>>(emptyMap())
  private val writeLock = Mutex()

  fun failureFor(chatId: Uuid): Flow<ChatRegexChangeFailure?> = failures.map { it[chatId] }

  fun attach(chatId: Uuid, set: RegexSet) = enqueue(chatId, ChatRegexChangeFailure(ChatRegexChange.Attach, set.name)) {
    repository.attachToChat(chatId, set.id)
  }

  fun detach(chatId: Uuid, set: RegexSet) = enqueue(chatId, ChatRegexChangeFailure(ChatRegexChange.Detach, set.name)) {
    repository.detachFromChat(chatId, set.id)
  }

  fun reorder(chatId: Uuid, setIds: List<Uuid>) = enqueue(chatId, ChatRegexChangeFailure(ChatRegexChange.Reorder)) {
    repository.setChatSets(chatId, setIds)
  }

  fun clearFailure(chatId: Uuid) = failures.update { it - chatId }

  private fun enqueue(chatId: Uuid, onFailure: ChatRegexChangeFailure, write: suspend () -> Boolean) {
    clearFailure(chatId)
    scope.launch {
      val ok = writeLock.withLock { failingAs(false) { write() } }
      if (!ok) failures.update { it + (chatId to onFailure) }
    }
  }
}

class ChatRegexSetsSlot(
  private val reads: RegexSetReads,
  private val edits: ChatRegexSetEdits,
  private val onOpenSet: ((Uuid) -> Unit)? = null,
) : ChatRegexPanelSlot.Attached {
  override fun withOpenSet(onOpen: (Uuid) -> Unit): ChatRegexPanelSlot =
    ChatRegexSetsSlot(reads, edits, onOpen)

  @Composable
  override fun Row(page: ChatPage, onOpen: () -> Unit) {
    val attached = page.display.attachedRegexSets
    val value = if (attached.isEmpty()) stringResource(Res.string.chat_regex_sets_none) else attached.size.toString()
    PanelRow(
      icon = Res.drawable.ic_find_replace,
      label = stringResource(Res.string.chat_regex_sets),
      value = value,
      onClick = onOpen,
    )
  }

  @Composable
  override fun ColumnScope.ListPage(page: ChatPage, onBack: () -> Unit, onAttach: () -> Unit) {
    val failure by remember(page.chat.id) { edits.failureFor(page.chat.id) }.collectAsState(null)
    val navigator = LocalShellNavigator.current
    val openFromChat = onOpenSet ?: navigator::openRegexSetFromChat
    ChatRegexSetsListContent(
      attached = page.display.attachedRegexSets,
      failure = failure,
      onBack = { edits.clearFailure(page.chat.id); onBack() },
      onAttach = onAttach,
      onEdit = openFromChat,
      onDetach = { set -> edits.detach(page.chat.id, set) },
      onReorder = { orderedIds -> edits.reorder(page.chat.id, orderedIds) },
    )
  }

  @Composable
  override fun ColumnScope.AttachPage(page: ChatPage, onBack: () -> Unit) {
    val allSets by remember {
      reads.observeNewestFirst()
        .map<List<ListedRegexSet>, List<RegexSet>?> { list -> list.map(ListedRegexSet::set) }
        .fallingBackTo(null)
    }.collectAsState(emptyList())
    AttachRegexSetPickerContent(
      allSets = allSets,
      attachedIds = page.display.attachedRegexSets.mapTo(HashSet(), RegexSet::id),
      chatTitle = page.chat.title,
      onAttach = { set -> edits.attach(page.chat.id, set); onBack() },
      onBack = onBack,
    )
  }
}

private data class ChatSetReorderState(
  val scroll: androidx.compose.foundation.ScrollState,
  val viewport: ScrollViewport,
  val places: ColumnRowPlaces<Uuid>,
  val rows: RowMoves<Uuid>,
  val news: ReorderNews?,
)

@Composable
private fun rememberChatSetReorderState(
  attached: List<RegexSet>,
  onReorder: (List<Uuid>) -> Unit,
): ChatSetReorderState {
  val scroll = rememberScrollState()
  val viewport = remember(scroll) { ScrollViewport(scroll) }
  val places = remember(viewport) { ColumnRowPlaces<Uuid>(viewport) }
  val scope = rememberCoroutineScope()
  val lift = remember(places, scope) { RowLift(places, scope) }
  val settleSpec = GlorianaTheme.motion.spatial.default.spec<Float>()
  val byId = remember(attached) { attached.associateBy(RegexSet::id) }
  var pendingOrder by remember { mutableStateOf<List<Uuid>?>(null) }
  SideEffect(attached) { pendingOrder = null }
  val arranged = pendingOrder ?: remember(attached) { attached.map(RegexSet::id) }
  var news by remember { mutableStateOf<ReorderNews?>(null) }
  var newsSerial by remember { mutableIntStateOf(0) }
  val movedFormat = stringResource(Res.string.regex_moved_chat_set)
  SideEffect(arranged) {
    places.keep(arranged)
    lift.arrangedChanged()
  }
  ScrollWhileDragging(lift)
  val rows = remember(arranged, byId, lift, settleSpec, movedFormat) {
    object : RowMoves<Uuid> {
      override val lift: RowLift<Uuid> = lift
      override val arranged: List<Uuid> = arranged

      override fun name(key: Uuid): String = byId[key]?.name.orEmpty()

      override fun move(key: Uuid, step: Step) {
        val next = arranged.stepped(key, step) ?: return
        pendingOrder = next
        onReorder(next)
        news = ReorderNews(movedToPlace(movedFormat, name(key), next.indexOf(key) + 1, next.size), ++newsSerial)
      }

      override fun drop() {
        lift.drop(settleSpec)?.let { dropped ->
          pendingOrder = dropped.order
          onReorder(dropped.order)
          val place = dropped.order.indexOf(dropped.key) + 1
          news = ReorderNews(movedToPlace(movedFormat, name(dropped.key), place, dropped.order.size), ++newsSerial)
        }
      }
    }
  }
  return ChatSetReorderState(scroll, viewport, places, rows, news)
}

@Composable
internal fun ColumnScope.ChatRegexSetsListContent(
  attached: List<RegexSet>,
  failure: ChatRegexChangeFailure?,
  onBack: () -> Unit,
  onAttach: () -> Unit,
  onEdit: (Uuid) -> Unit,
  onDetach: (RegexSet) -> Unit,
  onReorder: (List<Uuid>) -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val byId = remember(attached) { attached.associateBy(RegexSet::id) }
  val reorder = rememberChatSetReorderState(attached, onReorder)
  val lift = reorder.rows.lift
  val shownSets = reorder.rows.shown.mapNotNull(byId::get)
  PickerHeader(stringResource(Res.string.chat_regex_sets), PickerExit.Back, onBack)
  reorder.news?.let { current ->
    Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = current.text })
  }
  Column(
    reorder.viewport.modifier
      .weight(1f)
      .fillMaxWidth()
      .verticalScroll(reorder.scroll)
      .padding(start = spacing.s16, end = spacing.s16, bottom = spacing.s16),
  ) {
    SubtleLine(stringResource(Res.string.chat_regex_sets_line))
    failure?.let { ChatRegexFailureNote(it) }
    PanelFrame(Modifier.padding(top = spacing.s12)) {
      shownSets.forEach { set ->
        key(set.id) {
          val lifted = lift.lifted == set.id || lift.settling == set.id
          AttachedRegexSetRow(
            set = set,
            rows = reorder.rows,
            onEdit = { onEdit(set.id) },
            onDetach = { onDetach(set) },
            modifier = Modifier.trackRow(reorder.places, set.id)
              .zIndex(if (lifted) 1f else 0f)
              .graphicsLayer { translationY = lift.translation(set.id) },
          )
          RowDivider()
        }
      }
      AddRow(stringResource(Res.string.attach_a_regex_set), onAttach, AddRowSize.S, Modifier.padding(spacing.s8))
    }
    SubtleLine(stringResource(Res.string.chat_regex_sets_footer), Modifier.padding(top = spacing.s12))
  }
}

@Composable
private fun AttachedRegexSetRow(
  set: RegexSet,
  rows: RowMoves<Uuid>,
  onEdit: () -> Unit,
  onDetach: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val widthClass = GlorianaTheme.widthClass
  val actionSize = ButtonSize.XS.minHeight
  val endPadding = widthClass.gapPast(actionSize, spacing.s12)
  Row(
    modifier.fillMaxWidth().padding(end = endPadding, top = spacing.s8, bottom = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    ReorderHandle(rows, set.id)
    RowTile(Res.drawable.ic_find_replace, ListDensity.Screen)
    Column(Modifier.weight(1f)) {
      Text(set.name, style = type.bodyLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(
        pluralStringResource(Res.plurals.regex_set_replacements_on, set.scripts.size, set.scripts.size, set.scriptsOn),
        style = type.bodyMedium,
        color = colors.textMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(widthClass.gapPast(actionSize, spacing.s8))) {
      GlorianaIconButton(
        Res.drawable.ic_edit_20,
        stringResource(Res.string.edit_regex_set, set.name),
        onEdit,
        size = actionSize,
      )
      GlorianaIconButton(
        Res.drawable.ic_close_20,
        stringResource(Res.string.detach_regex_set, set.name),
        onDetach,
        size = actionSize,
      )
    }
  }
}

@Composable
internal fun ColumnScope.AttachRegexSetPickerContent(
  allSets: List<RegexSet>?,
  attachedIds: Set<Uuid>,
  chatTitle: String,
  onAttach: (RegexSet) -> Unit,
  onBack: () -> Unit,
) {
  PickerHeader(stringResource(Res.string.attach_a_regex_set), PickerExit.Back, onBack, subtitle = chatTitle)
  if (allSets == null) {
    NoteCard(Modifier.padding(GlorianaTheme.spacing.s16)) {
      NoteLine(
        boldThenPlain(
          stringResource(Res.string.chat_regex_load_error),
          stringResource(Res.string.chat_regex_nothing_changed),
        ),
      )
    }
    return
  }
  if (allSets.isEmpty()) {
    Text(
      stringResource(Res.string.regex_attach_picker_empty),
      Modifier.padding(horizontal = GlorianaTheme.spacing.s24, vertical = GlorianaTheme.spacing.s16),
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
    )
    return
  }
  val options = PickerOptions(allSets, RegexSet::id, RegexSet::name, line = { null })
  SearchablePickerList(options, RegexAttachPickerText) { match, _ ->
    AttachRegexSetRow(match, attached = match.item.id in attachedIds, onAttach = { onAttach(match.item) })
  }
}

@Composable
private fun AttachRegexSetRow(match: PickerMatch<RegexSet>, attached: Boolean, onAttach: () -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val set = match.item
  val count = pluralStringResource(Res.plurals.regex_set_replacements, set.scripts.size, set.scripts.size)
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(GlorianaTheme.shapes.control, enabled = !attached, onClick = onAttach)
      .then(if (attached) Modifier.semantics { disabled() } else Modifier)
      .heightIn(min = PickerRowHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    RowTile(Res.drawable.ic_find_replace, ListDensity.Screen)
    Column(Modifier.weight(1f)) {
      Text(
        highlighted(set.name, match.inName),
        style = type.titleMedium,
        color = colors.text.disabledUnless(!attached),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        if (attached) stringResource(Res.string.regex_attach_replacements_attached, count) else count,
        style = type.bodyMedium,
        color = colors.textMuted.disabledUnless(!attached),
        maxLines = 1,
      )
    }
    if (attached) Icon(painterResource(Res.drawable.ic_check_20), null, tint = colors.textMuted)
  }
}

@Composable
private fun ChatRegexFailureNote(failure: ChatRegexChangeFailure) {
  val headline = when (failure.change) {
    ChatRegexChange.Attach -> stringResource(Res.string.chat_regex_not_attached, failure.setName)
    ChatRegexChange.Detach -> stringResource(Res.string.chat_regex_not_detached, failure.setName)
    ChatRegexChange.Reorder -> stringResource(Res.string.chat_regex_not_reordered)
  }
  NoteCard(Modifier.padding(top = GlorianaTheme.spacing.s12)) {
    NoteLine(boldThenPlain(headline, stringResource(Res.string.chat_regex_nothing_changed)))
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
