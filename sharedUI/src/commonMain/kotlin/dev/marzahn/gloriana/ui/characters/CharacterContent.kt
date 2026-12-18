package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.chats.StartChatButton
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.FieldInView
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconToggle
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.ImageLoad
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.deleteMenuItem
import dev.marzahn.gloriana.ui.components.MetaText
import dev.marzahn.gloriana.ui.components.NotDeletedNote
import dev.marzahn.gloriana.ui.components.NotSavedCopy
import dev.marzahn.gloriana.ui.components.NotSavedNote
import dev.marzahn.gloriana.ui.components.NoteAction
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.opensFullScreenAvatar
import dev.marzahn.gloriana.ui.components.rememberImageFile
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.PinnedActions
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.SaveButton
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.SkeletonSurface
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.exportNote
import dev.marzahn.gloriana.ui.itempages.FocusOnceWhenNew
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.rememberScrollViewport
import dev.marzahn.gloriana.ui.lorebooks.attach.LorebooksNotLoadedNote
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.all_characters
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_this_character
import dev.marzahn.gloriana.ui.resources.delete_unread_failed
import dev.marzahn.gloriana.ui.resources.delete_unread_failed_detail
import dev.marzahn.gloriana.ui.resources.export
import dev.marzahn.gloriana.ui.resources.export_again
import dev.marzahn.gloriana.ui.resources.exporting
import dev.marzahn.gloriana.ui.resources.favourite
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_drive_file_move
import dev.marzahn.gloriana.ui.resources.ic_favorite
import dev.marzahn.gloriana.ui.resources.ic_favorite_filled
import dev.marzahn.gloriana.ui.resources.ic_file_save_20
import dev.marzahn.gloriana.ui.resources.more
import dev.marzahn.gloriana.ui.resources.new_character
import dev.marzahn.gloriana.ui.resources.not_saved_detail
import dev.marzahn.gloriana.ui.resources.not_saved_gone
import dev.marzahn.gloriana.ui.resources.not_saved_gone_detail
import dev.marzahn.gloriana.ui.resources.not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.page_error
import dev.marzahn.gloriana.ui.resources.page_error_detail
import dev.marzahn.gloriana.ui.resources.retry_first
import dev.marzahn.gloriana.ui.resources.save_changes_first
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val HeaderAvatar = 56.dp
private val SkeletonName = 160.dp
private val SkeletonMeta = 100.dp
private val SkeletonActions = 40.dp
private val SkeletonPanel = 200.dp

private val CharacterSaveFailures =
  NotSavedCopy.forANamedItem(Res.string.not_saved_storage_detail, Res.string.not_saved_detail)

class PageActions(
  val onBack: () -> Unit = {},
  val onRetry: () -> Unit = {},
  val onReloadUnreadPage: () -> Unit = {},
  val onExport: () -> Unit = {},
  val onDismissExportNote: () -> Unit = {},
  val onAvatar: () -> Unit = {},
  val onDelete: () -> Unit = {},
  val onSave: () -> Unit = {},
  val onEdit: (CharacterEdit) -> Unit = {},
  val onAddGreeting: (GreetingList) -> Int? = { null },
  val onPickAvatar: (PickedFile) -> Unit = {},
  val onToggleFavourite: () -> Unit = {},
  val onMoveToFolder: () -> Unit = {},
)

class PageFocus(val name: FieldInView = FieldInView(), val depth: FieldInView = FieldInView()) {
  fun of(target: FocusTarget): FieldInView = when (target) {
    FocusTarget.Name -> name
    FocusTarget.Depth -> depth
  }
}

@Composable
internal fun CharacterContent(
  state: CharacterPageState,
  actions: PageActions,
  modifier: Modifier = Modifier,
  from: LibraryPageFrom = LibraryPageFrom.Library,
  focus: PageFocus = remember { PageFocus() },
  backLabel: String? = null,
  knownTags: List<TagWithCount> = emptyList(),
  isFavourite: Boolean = false,
  favouriteAnnouncement: String? = null,
) {
  FocusOnceWhenNew(state.isNew, focus.name.focus)
  val viewport = rememberScrollViewport()
  val back = from.back(Res.string.all_characters, actions.onBack)
  val resolvedBack = if (from == LibraryPageFrom.Library && backLabel != null) {
    PageBack(backLabel, back.onBack, back.shown, back.exit)
  } else {
    back
  }
  val shown = state as? CharacterPageState.Shown
  val notices = shown?.visibleNotices()
  DetailPage(
    back = resolvedBack,
    modifier = modifier,
    viewport = viewport,
    header = shown?.let { page -> { Header(page, actions, isFavourite, favouriteAnnouncement) } },
    pinnedActions = shown?.let { page ->
      PinnedActions(noticeKey = notices) {
        SaveButton(page.session.isSaving, page.canSave, actions.onSave)
        page.stored?.let { StartChatButton(it.character.id, kind = ButtonKind.Secondary) }
      }
    },
  ) {
    when (state) {
      CharacterPageState.Loading -> Skeleton { PageSkeleton() }
      is CharacterPageState.CouldNotLoad -> UnreadPageNote(state, actions)
      CharacterPageState.LorebooksNotLoaded -> LorebooksNotLoadedNote(actions.onRetry)
      CharacterPageState.Gone -> Unit
      is CharacterPageState.Shown -> ShownBody(state, notices, actions, focus, viewport, knownTags)
    }
  }
}

private data class CharacterNotices(
  val exportFailed: ExportState.NotSaved?,
  val exportRunning: ExportState.Running?,
  val deleteFailed: Boolean,
  val notSaved: CharacterSaveFailure?,
)

private fun CharacterPageState.Shown.visibleNotices(): CharacterNotices? {
  val exportFailed = stored?.export as? ExportState.NotSaved
  val exportRunning = stored?.export as? ExportState.Running
  val deleteFailed = stored?.delete?.progress == DeleteProgress.Failed
  val notSaved = session.notSaved
  val hasAny = deleteFailed || exportFailed != null || exportRunning != null || notSaved != null
  return if (hasAny) CharacterNotices(exportFailed, exportRunning, deleteFailed, notSaved) else null
}

@Composable
private fun UnreadPageNote(state: CharacterPageState.CouldNotLoad, actions: PageActions) {
  val (headline, detail) = when (state.delete.progress) {
    DeleteProgress.Failed -> Res.string.delete_unread_failed to Res.string.delete_unread_failed_detail
    DeleteProgress.Idle, DeleteProgress.Confirming, DeleteProgress.Deleting ->
      Res.string.page_error to Res.string.page_error_detail
  }
  val delete = NoteAction(
    stringResource(Res.string.delete),
    actions.onDelete,
    icon = Res.drawable.ic_delete,
    spokenLabel = stringResource(Res.string.delete_this_character),
  )
  RetryNote(stringResource(headline), detail, actions.onReloadUnreadPage, otherAction = delete)
}

@Composable
private fun ShownBody(
  page: CharacterPageState.Shown,
  notices: CharacterNotices?,
  actions: PageActions,
  focus: PageFocus,
  viewport: ScrollViewport,
  knownTags: List<TagWithCount>,
) {
  val spacing = GlorianaTheme.spacing
  if (notices != null) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      notices.exportFailed?.let { failed ->
        exportNote(failed)?.let { note ->
          NoteCard(onDismiss = actions.onDismissExportNote) {
            NoteLine(note)
            GlorianaButton(
              stringResource(Res.string.export_again),
              actions.onExport,
              icon = Res.drawable.ic_file_save_20,
            )
          }
        }
      }
      if (notices.deleteFailed) NotDeletedNote(page.copy.name, actions.onDelete)
      notices.exportRunning?.let { RunningLine(stringResource(Res.string.exporting, it.fileName)) }
      notices.notSaved?.let { failure ->
        NotSavedLine(failure, page.copy.name.trim().ifEmpty { page.stored?.character?.fields?.name.orEmpty() })
      }
    }
  }
  val editing = CharacterFieldEditing(
    name = focus.name,
    depth = focus.depth,
    onEdit = actions.onEdit,
    onAddGreeting = actions.onAddGreeting,
    onAvatar = actions.onPickAvatar,
    onRetry = actions.onRetry,
    viewport = viewport,
    knownTags = knownTags,
  )
  CharacterPanels(page, editing)
}

@Composable
private fun Header(
  page: CharacterPageState.Shown,
  actions: PageActions,
  isFavourite: Boolean,
  favouriteAnnouncement: String?,
) {
  val shape = GlorianaTheme.shapes.panel
  val name = page.copy.name
  val meta = if (page.stored == null) {
    null
  } else {
    characterMeta(page.copy.text(CharacterText.Creator), page.copy.text(CharacterText.Version))
  }
  DetailHeader(
    tile = {
      val maxSidePx = with(LocalDensity.current) { HeaderAvatar.roundToPx() }
      val hasImage = rememberImageFile(page.avatarPath, maxSidePx).value is ImageLoad.Ready
      val framed = Modifier.size(HeaderAvatar).let {
        if (hasImage) it.opensFullScreenAvatar(name, shape, actions.onAvatar) else it.clip(shape)
      }
      CharacterPicture(page.edited.pictureId, name, page.avatarPath, framed)
    },
    name = PageName.of(name, stringResource(Res.string.new_character)),
    meta = {
      if (page.stored == null) {
        MetaText(stringResource(Res.string.not_saved_yet))
      } else {
        CharacterHeaderMeta(meta)
      }
    },
    metaModifier = meta?.spoken?.let { spoken ->
      Modifier.clearAndSetSemantics { text = AnnotatedString(spoken) }
    } ?: Modifier,
    actions = {
      page.stored?.let { stored ->
        Row {
          if (favouriteAnnouncement != null) {
            Box(
              Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = favouriteAnnouncement
              },
            )
          }
          GlorianaIconToggle(
            icon = painterResource(if (isFavourite) Res.drawable.ic_favorite_filled else Res.drawable.ic_favorite),
            contentDescription = stringResource(Res.string.favourite),
            checked = isFavourite,
            onCheckedChange = { actions.onToggleFavourite() },
            tint = if (isFavourite) GlorianaTheme.colors.accentText else GlorianaTheme.colors.textMuted,
          )
          CharacterMoreMenu(page, stored, actions)
        }
      }
    },
  )
}

@Composable
private fun CharacterMoreMenu(page: CharacterPageState.Shown, stored: StoredPage, actions: PageActions) {
  val running = stored.export is ExportState.Running
  val exportBlocked = when {
    stored.partial -> stringResource(Res.string.retry_first)
    page.hasChanges -> stringResource(Res.string.save_changes_first)
    else -> null
  }
  GlorianaMoreMenu(
    stringResource(Res.string.more),
    listOf(
      MenuItem(stringResource(Res.string.folder_move_to), Res.drawable.ic_drive_file_move, actions.onMoveToFolder),
      MenuItem(
        stringResource(Res.string.export),
        Res.drawable.ic_file_save_20,
        actions.onExport,
        enabled = !running && exportBlocked == null,
        detail = exportBlocked,
      ),
      deleteMenuItem(enabled = !running, onClick = actions.onDelete),
    ),
  )
}

@Composable
private fun NotSavedLine(failure: CharacterSaveFailure, name: String) {
  when (failure) {
    CharacterSaveFailure.Storage -> NotSavedNote(SaveFailure.Storage, CharacterSaveFailures, name)
    CharacterSaveFailure.Other -> NotSavedNote(SaveFailure.Other, CharacterSaveFailures, name)
    CharacterSaveFailure.Gone -> NoteCard {
      val headline = stringResource(Res.string.not_saved_gone, name)
      NoteLine(boldThenPlain(headline, stringResource(Res.string.not_saved_gone_detail)))
    }
  }
}

@Composable
private fun PageSkeleton() {
  val spacing = GlorianaTheme.spacing
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
      SkeletonBlock(Modifier.size(HeaderAvatar))
      Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
        SkeletonBlock(Modifier.size(width = SkeletonName, height = spacing.s20))
        SkeletonBlock(Modifier.size(width = SkeletonMeta, height = spacing.s12))
      }
    }
    SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonActions))
    SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonPanel), on = SkeletonSurface.Raised)
  }
}
