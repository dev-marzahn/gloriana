package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.LorebooksOnUpdate
import dev.marzahn.gloriana.ui.characters.CharacterMetaRow
import dev.marzahn.gloriana.ui.characters.FocusFirstForKeyboard
import dev.marzahn.gloriana.ui.characters.fields.FieldBlock
import dev.marzahn.gloriana.ui.characters.fields.FieldContent
import dev.marzahn.gloriana.ui.characters.fields.rememberFieldBlocks
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.FullScreenAvatar
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.GlorianaSnackbarHost
import dev.marzahn.gloriana.ui.components.ImageLoad
import dev.marzahn.gloriana.ui.components.InfoBox
import dev.marzahn.gloriana.ui.components.SheetRest
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.SkeletonSurface
import dev.marzahn.gloriana.ui.components.opensFullScreenAvatar
import dev.marzahn.gloriana.ui.components.rememberRemoteImage
import dev.marzahn.gloriana.ui.files.ImportDisabledHint
import dev.marzahn.gloriana.ui.library.SheetButtons
import dev.marzahn.gloriana.ui.library.SheetTitle
import dev.marzahn.gloriana.ui.messages.show
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.already_copy
import dev.marzahn.gloriana.ui.resources.already_title
import dev.marzahn.gloriana.ui.resources.already_update
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.ic_content_copy_20
import dev.marzahn.gloriana.ui.resources.ic_download_20
import dev.marzahn.gloriana.ui.resources.ic_lock
import dev.marzahn.gloriana.ui.resources.ic_login_20
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.ic_visibility_off
import dev.marzahn.gloriana.ui.resources.janitor_already_text
import dev.marzahn.gloriana.ui.resources.janitor_already_text_lorebook_attached
import dev.marzahn.gloriana.ui.resources.janitor_already_text_lorebook_refreshes
import dev.marzahn.gloriana.ui.resources.janitor_already_text_lorebooks_beside
import dev.marzahn.gloriana.ui.resources.janitor_already_text_lorebooks_stay
import dev.marzahn.gloriana.ui.resources.janitor_import
import dev.marzahn.gloriana.ui.resources.janitor_importing
import dev.marzahn.gloriana.ui.resources.janitor_preview_closed
import dev.marzahn.gloriana.ui.resources.janitor_preview_hidden
import dev.marzahn.gloriana.ui.resources.janitor_preview_private_lorebook
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_to_import
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val PreviewAvatarWidth = 72.dp
private val PreviewAvatarHeight = 96.dp
private val PreviewButtonHeight = 48.dp
private val DescriptionPlaceholderLineHeight = 16.dp
private const val DESCRIPTION_PLACEHOLDER_CHARS_PER_LINE = 60
private const val DESCRIPTION_PLACEHOLDER_MAX_LINES = 8
private const val DESCRIPTION_PLACEHOLDER_LAST_LINE_WIDTH = 0.65f

private data class ResolvedPreview(
  val id: String,
  val name: String,
  val creator: String,
  val description: String,
  val tags: List<String>,
  val avatarUrl: String?,
  val hiddenAllowed: Boolean,
  val hiddenAndClosed: Boolean,
  val privateLorebook: Boolean,
)

private fun JanitorPreviewDialogState.resolve(signedIn: Boolean): ResolvedPreview {
  val d = details
  val closed = d != null && d.definitionHidden && !d.allowProxy && signedIn
  return ResolvedPreview(
    id = summary.id,
    name = d?.name?.ifBlank { summary.name } ?: summary.name,
    creator = d?.creatorName?.ifBlank { summary.creatorName } ?: summary.creatorName,
    description = d?.description ?: summary.description,
    tags = d?.tags?.takeIf { it.isNotEmpty() } ?: summary.tags,
    avatarUrl = d?.avatarUrl ?: summary.avatarUrl,
    hiddenAllowed = d != null && d.definitionHidden && !closed,
    hiddenAndClosed = closed,
    privateLorebook = signedIn && d?.hasPrivateLorebook == true,
  )
}

@Composable
internal fun JanitorNoticeHost(
  notice: JanitorNotice?,
  onConsume: (Uuid) -> Unit,
  modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }
  val navigator = LocalShellNavigator.current
  val currentConsume by rememberUpdatedState(onConsume)
  LaunchedEffect(notice?.id) {
    val active = notice ?: return@LaunchedEffect
    snackbarHostState.show(active.message, navigator) { currentConsume(active.id) }
  }
  GlorianaSnackbarHost(snackbarHostState, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JanitorPreviewSheet(
  preview: JanitorPreviewDialogState,
  signedIn: Boolean,
  importingThisCard: Boolean,
  anyImportRunning: Boolean,
  failure: JanitorImportError?,
  keysUnreadable: Boolean,
  notice: JanitorNotice?,
  fetchAvatar: suspend (String) -> ByteArray?,
  onImport: () -> Unit,
  onSignIn: () -> Unit,
  onConsumeNotice: (Uuid) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  windowInsets: WindowInsets = BottomSheetDefaults.modalWindowInsets,
  rememberBlocks: @Composable (String) -> State<List<FieldBlock>?> = { rememberFieldBlocks(it) },
) {
  val resolved = preview.resolve(signedIn)
  val needsSignIn = !signedIn || failure == JanitorImportError.NeedsSignIn
  val maxSidePx = with(LocalDensity.current) {
    maxOf(PreviewAvatarWidth, PreviewAvatarHeight).roundToPx().coerceAtLeast(1)
  }
  val avatarLoad by rememberRemoteImage(resolved.avatarUrl, maxSidePx, fetchAvatar)
  val fullBitmap = (avatarLoad as? ImageLoad.Ready)?.bitmap
  var enlarged by remember(resolved.id) { mutableStateOf(false) }

  GlorianaSheet(onDismiss, modifier, rest = SheetRest.HeldPartial, windowInsets = windowInsets) {
    Box(Modifier.fillMaxWidth().weight(1f, fill = false)) {
      PreviewBody(
        resolved = resolved,
        avatarLoad = avatarLoad,
        onAvatar = { enlarged = true },
        rememberBlocks = rememberBlocks,
        modifier = Modifier.fillMaxWidth(),
      )
      JanitorNoticeHost(
        notice = notice,
        onConsume = onConsumeNotice,
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
      )
    }
    if (!resolved.hiddenAndClosed) {
      PreviewFooter(
        cardName = resolved.name,
        needsSignIn = needsSignIn,
        importingThisCard = importingThisCard,
        otherImportRunning = anyImportRunning && !importingThisCard,
        failure = failure,
        keysUnreadable = keysUnreadable,
        onImport = onImport,
        onSignIn = onSignIn,
      )
    }
  }
  if (enlarged && fullBitmap != null) {
    FullScreenAvatar(resolved.name, fullBitmap) { enlarged = false }
  }
}

@Composable
private fun PreviewBody(
  resolved: ResolvedPreview,
  avatarLoad: ImageLoad,
  onAvatar: () -> Unit,
  rememberBlocks: @Composable (String) -> State<List<FieldBlock>?>,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.panel
  Column(modifier.verticalScroll(rememberScrollState())) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(spacing.s16),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val avatarModifier = Modifier.size(PreviewAvatarWidth, PreviewAvatarHeight).let { base ->
        if (avatarLoad is ImageLoad.Ready) {
          base.opensFullScreenAvatar(resolved.name, shape, onAvatar)
        } else {
          base.clip(shape)
        }
      }
      JanitorPictureFrame(
        cardId = resolved.id,
        name = resolved.name,
        load = avatarLoad,
        modifier = avatarModifier,
      )
      Column(Modifier.weight(1f)) {
        Text(resolved.name, style = GlorianaTheme.type.material.headlineSmall, color = colors.text)
        CharacterMetaRow(resolved.creator, version = "")
      }
    }
    if (resolved.tags.isNotEmpty()) JanitorWrappedTags(resolved.tags, Modifier.padding(top = spacing.s12))
    if (resolved.description.isNotBlank()) {
      val blocks = rememberBlocks(resolved.description).value
      if (blocks != null) {
        FieldContent(blocks, colors.raised, Modifier.padding(top = spacing.s16))
      } else {
        DescriptionPlaceholder(resolved.description, Modifier.padding(top = spacing.s16))
      }
    }
    if (resolved.hiddenAllowed) {
      InfoBox(Res.drawable.ic_visibility_off, Res.string.janitor_preview_hidden, Modifier.padding(top = spacing.s16))
    }
    if (resolved.hiddenAndClosed) {
      InfoBox(Res.drawable.ic_lock, Res.string.janitor_preview_closed, Modifier.padding(top = spacing.s16))
    }
    if (resolved.privateLorebook) {
      InfoBox(
        Res.drawable.ic_menu_book,
        Res.string.janitor_preview_private_lorebook,
        Modifier.padding(top = spacing.s12),
      )
    }
  }
}

@Composable
private fun DescriptionPlaceholder(description: String, modifier: Modifier = Modifier) {
  val lineCount = ((description.length + DESCRIPTION_PLACEHOLDER_CHARS_PER_LINE - 1) /
    DESCRIPTION_PLACEHOLDER_CHARS_PER_LINE)
    .coerceIn(1, DESCRIPTION_PLACEHOLDER_MAX_LINES)
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    repeat(lineCount) { index ->
      val widthFraction = if (index == lineCount - 1 && lineCount > 1) {
        DESCRIPTION_PLACEHOLDER_LAST_LINE_WIDTH
      } else {
        1f
      }
      SkeletonBlock(
        Modifier.fillMaxWidth(widthFraction).height(DescriptionPlaceholderLineHeight),
        on = SkeletonSurface.Raised,
      )
    }
  }
}

@Composable
private fun PreviewFooter(
  cardName: String,
  needsSignIn: Boolean,
  importingThisCard: Boolean,
  otherImportRunning: Boolean,
  failure: JanitorImportError?,
  keysUnreadable: Boolean,
  onImport: () -> Unit,
  onSignIn: () -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  Column(
    Modifier.fillMaxWidth().padding(top = spacing.s16),
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    if (failure != null) {
      JanitorImportErrorNote(
        cardName = cardName,
        error = failure,
        keysUnreadable = keysUnreadable,
        onRetryImport = onImport,
        onSignIn = onSignIn,
      )
    }
    PreviewActionButton(
      needsSignIn = needsSignIn,
      importingThisCard = importingThisCard,
      otherImportRunning = otherImportRunning,
      onImport = onImport,
      onSignIn = onSignIn,
    )
  }
}

@Composable
private fun PreviewActionButton(
  needsSignIn: Boolean,
  importingThisCard: Boolean,
  otherImportRunning: Boolean,
  onImport: () -> Unit,
  onSignIn: () -> Unit,
) {
  val tall = Modifier.fillMaxWidth().heightIn(min = PreviewButtonHeight)
  when {
    needsSignIn -> GlorianaButton(
      stringResource(Res.string.janitor_sign_in_to_import),
      onSignIn,
      tall,
      kind = ButtonKind.Primary,
      icon = Res.drawable.ic_login_20,
    )
    importingThisCard -> GlorianaButton(
      stringResource(Res.string.janitor_importing),
      onClick = {},
      tall,
      kind = ButtonKind.Primary,
      icon = Res.drawable.ic_download_20,
      enabled = false,
    )
    else -> Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
      GlorianaButton(
        stringResource(Res.string.janitor_import),
        onImport,
        tall,
        kind = ButtonKind.Primary,
        icon = Res.drawable.ic_download_20,
        enabled = !otherImportRunning,
      )
      if (otherImportRunning) ImportDisabledHint()
    }
  }
}

@Composable
internal fun JanitorAlreadyInLibrarySheet(
  question: AlreadyInLibrary,
  onAnswer: (AlreadyInLibraryAnswer) -> Unit,
  modifier: Modifier = Modifier,
) {
  val answer = { choice: AlreadyInLibraryChoice ->
    onAnswer(AlreadyInLibraryAnswer(choice, forTheRestOfThePick = false))
  }
  val cancelFocus = remember { FocusRequester() }
  val name = question.existing.name
  GlorianaSheet({ answer(AlreadyInLibraryChoice.Cancel) }, modifier) {
    SheetTitle(stringResource(Res.string.already_title, name))
    Text(
      janitorAlreadyText(question),
      Modifier.padding(bottom = GlorianaTheme.spacing.s16),
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
    )
    val copy = @Composable { buttonModifier: Modifier ->
      GlorianaButton(
        stringResource(Res.string.already_copy),
        { answer(AlreadyInLibraryChoice.Copy) },
        buttonModifier,
        icon = Res.drawable.ic_content_copy_20,
      )
    }
    val update = @Composable { buttonModifier: Modifier ->
      GlorianaButton(
        stringResource(Res.string.already_update, name),
        { answer(AlreadyInLibraryChoice.Update) },
        buttonModifier,
        kind = ButtonKind.Danger,
      )
    }
    val cancel = @Composable { buttonModifier: Modifier ->
      GlorianaButton(
        stringResource(Res.string.cancel),
        { answer(AlreadyInLibraryChoice.Cancel) },
        buttonModifier.focusRequester(cancelFocus),
        kind = ButtonKind.Ghost,
      )
    }
    SheetButtons(listOf(copy, update, cancel), listOf(cancel, copy, update))
    FocusFirstForKeyboard(cancelFocus)
  }
}

@Composable
private fun janitorAlreadyText(question: AlreadyInLibrary): String = when (val lorebooks = question.lorebooks) {
  LorebooksOnUpdate.NoneInvolved -> stringResource(Res.string.janitor_already_text)
  LorebooksOnUpdate.StayAttached -> stringResource(Res.string.janitor_already_text_lorebooks_stay)
  LorebooksOnUpdate.FileAttachedBeside -> stringResource(Res.string.janitor_already_text_lorebooks_beside)
  is LorebooksOnUpdate.FileRefreshes ->
    stringResource(Res.string.janitor_already_text_lorebook_refreshes, lorebooks.lorebookName)
  LorebooksOnUpdate.FileAttached -> stringResource(Res.string.janitor_already_text_lorebook_attached)
}
