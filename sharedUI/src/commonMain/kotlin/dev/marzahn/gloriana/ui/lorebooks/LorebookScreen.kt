package dev.marzahn.gloriana.ui.lorebooks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.lorebook.LorebookPlaces
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.Mark
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.components.NotSavedCopy
import dev.marzahn.gloriana.ui.components.NotSavedNote
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.PinnedActions
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SaveButton
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.components.deleteMenuItem
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.folders.FolderMoveItem
import dev.marzahn.gloriana.ui.folders.ItemFolderMoveOverlays
import dev.marzahn.gloriana.ui.itempages.FocusOnceWhenNew
import dev.marzahn.gloriana.ui.itempages.ItemPageEffects
import dev.marzahn.gloriana.ui.itempages.NewItemLeaveCopy
import dev.marzahn.gloriana.ui.itempages.NewItemMessage
import dev.marzahn.gloriana.ui.itempages.PageLeaving
import dev.marzahn.gloriana.ui.itempages.leaveCopy
import dev.marzahn.gloriana.ui.lists.FavouriteHeaderToggle
import dev.marzahn.gloriana.ui.lists.ItemDeleteQuestion
import dev.marzahn.gloriana.ui.lists.ItemNotDeletedNote
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_lorebooks
import dev.marzahn.gloriana.ui.resources.discard_lorebook_title
import dev.marzahn.gloriana.ui.resources.discard_new_lorebook
import dev.marzahn.gloriana.ui.resources.discard_new_lorebook_unnamed
import dev.marzahn.gloriana.ui.resources.everywhere_mark
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.ic_drive_file_move
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.lorebook_delete_attached
import dev.marzahn.gloriana.ui.resources.lorebook_delete_exported_by
import dev.marzahn.gloriana.ui.resources.lorebook_delete_exported_by_one
import dev.marzahn.gloriana.ui.resources.lorebook_delete_text
import dev.marzahn.gloriana.ui.resources.lorebook_error
import dev.marzahn.gloriana.ui.resources.lorebook_error_detail
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.new_lorebook
import dev.marzahn.gloriana.ui.resources.not_saved_detail
import dev.marzahn.gloriana.ui.resources.not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.quit_name_new_lorebook
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

private val LorebookSaveFailures =
  NotSavedCopy.forANamedItem(Res.string.not_saved_storage_detail, Res.string.not_saved_detail)

private val NewLorebookLeaveCopy = NewItemLeaveCopy(
  Res.string.discard_lorebook_title,
  NewItemMessage.ByName(Res.string.discard_new_lorebook_unnamed, Res.string.discard_new_lorebook),
  Res.string.quit_name_new_lorebook,
)

@Composable
internal fun rememberLorebookPage(route: LorebookPart): LorebookViewModel {
  val viewModel: LorebookViewModel = koinViewModel()
  val sessions: LorebookSessions = koinInject()
  LaunchedEffect(viewModel, route) { viewModel.show(route) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shown = state as? LorebookPageState.Shown
  val leavingCopy = shown?.let { leaveCopy(it.savedName, it.draft.name, NewLorebookLeaveCopy) }
  ItemPageEffects(
    destination = route.from.destination,
    route = route,
    shownRoute = shown?.route?.let(route::onPage),
    leaving = PageLeaving(
      copy = leavingCopy.takeIf { route is LorebookPageRoute },
      losesEdits = viewModel::losesEditsOnLeave,
      discard = { sessions.discard(route.edited) },
    ),
    onClose = { sessions.closed(route.edited) },
    gone = state == LorebookPageState.Gone || shown?.lacksPartOf(route) == true,
  )
  return viewModel
}

private fun LorebookPageState.Shown.lacksPartOf(route: LorebookPart): Boolean =
  route is LorebookEntryRoute && draft.entries.none { it.id == route.entryId }

@Composable
internal fun LorebookSaveButton(
  page: LorebookPageState.Shown,
  onIntent: (LorebookIntent) -> Unit,
  beforeSave: () -> Boolean = { true },
) {
  SaveButton(page.session.isSaving, page.canSave, { if (beforeSave()) onIntent(LorebookIntent.Save) })
}

@Composable
internal fun LorebookSaveNote(page: LorebookPageState.Shown) {
  page.session.notSaved?.let { failure -> NotSavedNote(failure, LorebookSaveFailures, page.shownName) }
}

@Composable
fun LorebookScreen(route: LorebookPageRoute, modifier: Modifier = Modifier) {
  val viewModel = rememberLorebookPage(route)
  val navigator = LocalShellNavigator.current
  val nameFocus = remember { FocusRequester() }
  LaunchedEffect(viewModel) { viewModel.focusName.collect { nameFocus.requestFocus() } }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val knownTags by viewModel.knownTags.collectAsStateWithLifecycle()
  val isFavourite by viewModel.isFavourite.collectAsStateWithLifecycle()
  val currentFolderId by viewModel.currentFolderId.collectAsStateWithLifecycle()
  val favouriteAnnouncement by viewModel.favouriteAnnouncement.collectAsStateWithLifecycle()
  var movingToFolder by rememberSaveable { mutableStateOf(false) }
  val shown = state as? LorebookPageState.Shown
  val exports: LorebookExports = koinInject()
  DisposableEffect(exports, route) {
    exports.runs.pageShown(route.edited.id)
    onDispose { exports.runs.pageHidden(route.edited.id) }
  }
  val saver = rememberFileSaver { target -> viewModel.on(LorebookIntent.Export(target)) }
  val actions = LorebookPageActions(
    onBack = { navigator.pop(route.from.destination) },
    onIntent = viewModel::on,
    onOpenEntry = { entryId ->
      shown?.let { navigator.push(it.route.entryRoute(entryId), route.from.destination) }
    },
    onAddEntry = { viewModel.addEntry()?.let { navigator.push(it, route.from.destination) } },
    onExport = { shown?.savedName?.let(saver::chooseFor) },
    onToggleFavourite = { shown?.stored?.let { viewModel.toggleFavourite(it.id, it.name) } },
    onMoveToFolder = { movingToFolder = true },
  )
  LorebookPageContent(
    state,
    actions,
    nameFocus,
    modifier,
    route.from,
    route.folderName,
    (knownTags as? KnownTags.Loaded)?.tags.orEmpty(),
    isFavourite,
    favouriteAnnouncement,
  )
  shown?.stored?.let { stored ->
    LorebookDeleteQuestion(
      shown.session.work, stored.name, stored.entries.size, shown.places,
      onConfirm = { viewModel.on(LorebookIntent.ConfirmDelete) },
      onDismiss = { viewModel.on(LorebookIntent.CancelDelete) },
    )
    ItemFolderMoveOverlays(
      item = FolderMoveItem(stored.id, stored.name),
      currentFolderId = currentFolderId,
      mover = viewModel.folders,
      movingToFolder = movingToFolder,
      onDismissMove = { movingToFolder = false },
    )
  }
}

class LorebookPageActions(
  val onBack: () -> Unit = {},
  val onIntent: (LorebookIntent) -> Unit = {},
  val onOpenEntry: (Uuid) -> Unit = {},
  val onAddEntry: () -> Unit = {},
  val onExport: () -> Unit = {},
  val onToggleFavourite: () -> Unit = {},
  val onMoveToFolder: () -> Unit = {},
)

@Composable
internal fun LorebookPageContent(
  state: LorebookPageState,
  actions: LorebookPageActions,
  nameFocus: FocusRequester,
  modifier: Modifier = Modifier,
  from: LibraryPageFrom = LibraryPageFrom.Library,
  folderName: String? = null,
  knownTags: List<TagWithCount> = emptyList(),
  isFavourite: Boolean = false,
  favouriteAnnouncement: String? = null,
) {
  FocusOnceWhenNew(state.isNew, nameFocus)
  val back = if (from == LibraryPageFrom.Library && folderName != null) {
    PageBack(folderName, actions.onBack)
  } else {
    from.back(Res.string.back_to_lorebooks, actions.onBack)
  }
  val shown = state as? LorebookPageState.Shown
  DetailPage(
    back = back,
    modifier = modifier,
    header = shown?.let { page -> { Header(page, actions, isFavourite, favouriteAnnouncement) } },
    pinnedActions = shown?.let { page ->
      PinnedActions(noticeKey = LorebookNoticeKey.shownOn(page)) {
        LorebookSaveButton(page, actions.onIntent)
      }
    },
  ) {
    when (state) {
      LorebookPageState.Loading, LorebookPageState.Gone -> DetailSkeleton(SkeletonHeader.Tile, buttons = 1)
      LorebookPageState.CouldNotLoad ->
        RetryNote(stringResource(Res.string.lorebook_error), Res.string.lorebook_error_detail) {
          actions.onIntent(LorebookIntent.Retry)
        }
      is LorebookPageState.Shown -> {
        Outcome(state, actions)
        LorebookPanels(
          state,
          LorebookEditing(nameFocus, actions.onIntent, actions.onOpenEntry, actions.onAddEntry, knownTags),
        )
      }
    }
  }
}

private data class LorebookNoticeKey(
  val notSaved: SaveFailure? = null,
  val notDeleted: NotDeleted? = null,
  val export: ExportState? = null,
) {
  companion object {
    fun shownOn(page: LorebookPageState.Shown): LorebookNoticeKey? =
      LorebookNoticeKey(page.session.notSaved, page.session.work.notDeleted, page.export)
        .takeUnless { it == LorebookNoticeKey() }
  }
}

@Composable
private fun Header(
  page: LorebookPageState.Shown,
  actions: LorebookPageActions,
  isFavourite: Boolean,
  favouriteAnnouncement: String?,
) {
  val lorebook = page.draft
  DetailHeader(
    icon = Res.drawable.ic_menu_book,
    name = PageName.of(page.shownName, stringResource(Res.string.new_lorebook)),
    shared = page.stored?.id?.let(SharedItem::lorebook),
    meta = {
      val muted = GlorianaTheme.colors.textMuted
      val style = GlorianaTheme.type.material.bodyMedium
      if (page.stored == null) {
        Text(stringResource(Res.string.not_saved_yet), style = style, color = muted)
      } else {
        Text(entriesOnLine(lorebook.entries.size, lorebook.entriesOn), style = style, color = muted)
      }
      if (lorebook.global) Mark(stringResource(Res.string.everywhere_mark))
    },
    actions = {
      if (page.stored != null) {
        Row {
          FavouriteHeaderToggle(isFavourite, favouriteAnnouncement, actions.onToggleFavourite)
          GlorianaMoreMenu(
            stringResource(Res.string.more_for, page.savedName.orEmpty()),
            listOf(
              MenuItem(
                stringResource(Res.string.folder_move_to),
                Res.drawable.ic_drive_file_move,
                actions.onMoveToFolder,
              ),
              exportMenuItem(page.export, page.hasChanges, actions.onExport),
              deleteMenuItem { actions.onIntent(LorebookIntent.AskToDelete) },
            ),
          )
        }
      }
    },
  )
}

@Composable
private fun Outcome(page: LorebookPageState.Shown, actions: LorebookPageActions) {
  val session = page.session
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    LorebookSaveNote(page)
    ItemNotDeletedNote(session.work, page.savedName.orEmpty(), DefaultDeletion.Allowed, {
      actions.onIntent(LorebookIntent.AskToDelete)
    })
    LorebookExportNote(page.export, actions.onExport, { actions.onIntent(LorebookIntent.DismissExportNote) })
  }
}

@Composable
internal fun LorebookDeleteQuestion(
  work: ItemWork,
  name: String,
  entries: Int,
  places: LorebookPlaces,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  ItemDeleteQuestion(
    work,
    name,
    lines = { lorebookDeleteLines(name, entries, places) },
    onConfirm = onConfirm,
    onDismiss = onDismiss,
  )
}

@Composable
private fun lorebookDeleteLines(name: String, entries: Int, places: LorebookPlaces): List<String> = listOfNotNull(
  pluralStringResource(Res.plurals.lorebook_delete_text, entries, name, entries),
  if (places.isEmpty) null else stringResource(Res.string.lorebook_delete_attached, whereCounted(places)),
  exportedByLine(places.exportedBy),
)

@Composable
private fun exportedByLine(characters: List<String>): String? = when (characters.size) {
  0 -> null
  1 -> stringResource(Res.string.lorebook_delete_exported_by_one, characters.single())
  else -> pluralStringResource(Res.plurals.lorebook_delete_exported_by, characters.size, characters.size)
}
