package dev.marzahn.gloriana.ui.settings.shortcuts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.shortcuts.SHORTCUT_LABEL_MAX_CHARACTERS
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.logic.shortcuts.ShortcutRefusal
import dev.marzahn.gloriana.logic.shortcuts.characterCount
import dev.marzahn.gloriana.logic.shortcuts.characterOffsetAt
import dev.marzahn.gloriana.logic.shortcuts.storedCaretOffset
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.components.NotSavedCopy
import dev.marzahn.gloriana.ui.components.NotSavedLine
import dev.marzahn.gloriana.ui.components.NotSavedNote
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PinnedActions
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SaveButton
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.components.rememberFieldText
import dev.marzahn.gloriana.ui.itempages.ItemPageEffects
import dev.marzahn.gloriana.ui.itempages.NewItemLeaveCopy
import dev.marzahn.gloriana.ui.itempages.NewItemMessage
import dev.marzahn.gloriana.ui.itempages.PageLeaving
import dev.marzahn.gloriana.ui.itempages.leaveCopy
import dev.marzahn.gloriana.ui.lists.ItemDeleteQuestion
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkNotes
import dev.marzahn.gloriana.ui.lists.deleteMenuItem
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.discard_new_shortcut
import dev.marzahn.gloriana.ui.resources.discard_shortcut_title
import dev.marzahn.gloriana.ui.resources.ic_smart_button
import dev.marzahn.gloriana.ui.resources.ic_smart_button_20
import dev.marzahn.gloriana.ui.resources.joined_by_dot
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.new_shortcut_button
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.quit_name_new_shortcut_button
import dev.marzahn.gloriana.ui.resources.shortcut_button_error
import dev.marzahn.gloriana.ui.resources.shortcut_button_error_detail
import dev.marzahn.gloriana.ui.resources.shortcut_buttons
import dev.marzahn.gloriana.ui.resources.shortcut_delete_text
import dev.marzahn.gloriana.ui.resources.shortcut_field_label
import dev.marzahn.gloriana.ui.resources.shortcut_field_text
import dev.marzahn.gloriana.ui.resources.shortcut_label_count
import dev.marzahn.gloriana.ui.resources.shortcut_label_hint
import dev.marzahn.gloriana.ui.resources.shortcut_not_saved
import dev.marzahn.gloriana.ui.resources.shortcut_not_saved_storage
import dev.marzahn.gloriana.ui.resources.shortcut_not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.shortcut_panel_button
import dev.marzahn.gloriana.ui.resources.shortcut_refused_empty_label
import dev.marzahn.gloriana.ui.resources.shortcut_refused_empty_text
import dev.marzahn.gloriana.ui.resources.shortcut_refused_long_label
import dev.marzahn.gloriana.ui.resources.shortcut_text_hint
import dev.marzahn.gloriana.ui.resources.not_saved_detail
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private val ShortcutSaveFailures = NotSavedCopy(
  NotSavedLine(Res.string.shortcut_not_saved_storage, Res.string.shortcut_not_saved_storage_detail),
  NotSavedLine(Res.string.shortcut_not_saved, Res.string.not_saved_detail),
)

private val NewShortcutLeaveCopy = NewItemLeaveCopy(
  Res.string.discard_shortcut_title,
  NewItemMessage.Fixed(Res.string.discard_new_shortcut),
  Res.string.quit_name_new_shortcut_button,
)

class ShortcutPageActions(
  val onBack: () -> Unit = {},
  val onIntent: (ShortcutIntent) -> Unit = {},
)

class ShortcutFieldFocus(val label: FocusRequester = FocusRequester(), val text: FocusRequester = FocusRequester()) {
  fun request(field: ShortcutField) = when (field) {
    ShortcutField.Label -> label.requestFocus()
    ShortcutField.Text -> text.requestFocus()
  }
}

@Composable
fun ShortcutButtonScreen(route: ShortcutButtonRoute, modifier: Modifier = Modifier) {
  val viewModel: ShortcutButtonViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  val sessions: ShortcutSessions = koinInject()
  val focus = remember { ShortcutFieldFocus() }
  LaunchedEffect(viewModel, route) { viewModel.show(route) }
  LaunchedEffect(viewModel) { viewModel.focus.collect(focus::request) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shown = state as? ShortcutPageState.Shown
  ItemPageEffects(
    destination = Destination.Settings,
    route = route,
    shownRoute = shown?.route,
    leaving = PageLeaving(
      copy = shown?.let { leaveCopy(it.stored?.fields?.label, it.fields.label, NewShortcutLeaveCopy) },
      losesEdits = viewModel::losesEditsOnLeave,
      discard = { sessions.discard(route) },
    ),
    onClose = { sessions.closed(route) },
    gone = state == ShortcutPageState.Gone,
  )
  val actions = ShortcutPageActions(onBack = { navigator.pop(Destination.Settings) }, onIntent = viewModel::on)
  ShortcutPageContent(state, actions, focus, modifier)
  shown?.let { page ->
    ShortcutDeleteQuestion(
      page.session.work,
      page.savedLabel,
      onConfirm = { viewModel.on(ShortcutIntent.ConfirmDelete) },
      onDismiss = { viewModel.on(ShortcutIntent.CancelDelete) },
    )
  }
}

@Composable
internal fun ShortcutPageContent(
  state: ShortcutPageState,
  actions: ShortcutPageActions,
  focus: ShortcutFieldFocus,
  modifier: Modifier = Modifier,
) {
  val shown = state as? ShortcutPageState.Shown
  DetailPage(
    back = PageBack(stringResource(Res.string.shortcut_buttons), actions.onBack),
    modifier = modifier,
    header = shown?.let { page -> { Header(page) } },
    headerActions = shown?.let { page ->
      {
        if (page.stored != null) {
          GlorianaMoreMenu(
            stringResource(Res.string.more_for, page.savedLabel),
            listOf(
              deleteMenuItem(DefaultDeletion.Allowed, isDefault = false) {
                actions.onIntent(ShortcutIntent.AskToDelete)
              },
            ),
          )
        }
      }
    },
    pinnedActions = shown?.let { page ->
      PinnedActions(ShortcutNoticeKey.shownOn(page)) {
        SaveButton(page.session.isSaving, page.canSave, { actions.onIntent(ShortcutIntent.Save) })
      }
    },
  ) {
    when (state) {
      ShortcutPageState.Loading, ShortcutPageState.Gone -> DetailSkeleton(SkeletonHeader.Tile, buttons = 1)
      ShortcutPageState.CouldNotLoad ->
        RetryNote(stringResource(Res.string.shortcut_button_error), Res.string.shortcut_button_error_detail) {
          actions.onIntent(ShortcutIntent.Retry)
        }
      is ShortcutPageState.Shown -> {
        Outcome(state, actions.onIntent)
        ButtonPanel(state, focus) { actions.onIntent(ShortcutIntent.Edit(it)) }
      }
    }
  }
}

private data class ShortcutNoticeKey(
  val notSaved: SaveFailure? = null,
  val notDeleted: NotDeleted? = null,
) {
  companion object {
    fun shownOn(page: ShortcutPageState.Shown): ShortcutNoticeKey? =
      ShortcutNoticeKey(page.session.notSaved, page.session.work.notDeleted)
        .takeUnless { it == ShortcutNoticeKey() }
  }
}

@Composable
private fun Header(page: ShortcutPageState.Shown) {
  DetailHeader(
    icon = Res.drawable.ic_smart_button,
    name = PageName.of(page.savedLabel, stringResource(Res.string.new_shortcut_button)),
    meta = {
      if (page.stored == null) {
        Text(
          stringResource(Res.string.not_saved_yet),
          style = GlorianaTheme.type.material.bodyMedium,
          color = GlorianaTheme.colors.textMuted,
        )
      }
    },
  )
}

@Composable
private fun Outcome(page: ShortcutPageState.Shown, onIntent: (ShortcutIntent) -> Unit) {
  val session = page.session
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    session.notSaved?.let { failure -> NotSavedNote(failure, ShortcutSaveFailures, page.savedLabel) }
    ItemWorkNotes(
      session.work,
      page.savedLabel,
      DefaultDeletion.Allowed,
      onMakeDefault = {},
      onAskToDelete = { onIntent(ShortcutIntent.AskToDelete) },
    )
  }
}

@Composable
private fun ButtonPanel(page: ShortcutPageState.Shown, focus: ShortcutFieldFocus, onEdit: (ShortcutEdit) -> Unit) {
  val fields = page.fields
  val refusals = page.session.refusals
  val enabled = !page.session.isSaving
  val labelHint = stringResource(
    Res.string.joined_by_dot,
    stringResource(Res.string.shortcut_label_hint),
    stringResource(
      Res.string.shortcut_label_count,
      fields.label.trim().characterCount(),
      SHORTCUT_LABEL_MAX_CHARACTERS,
    ),
  )
  Panel(
    Res.drawable.ic_smart_button_20,
    stringResource(Res.string.shortcut_panel_button),
    listOf(
      {
        val refused = labelRefusal(refusals)
        LabelledField(
          stringResource(Res.string.shortcut_field_label),
          hint = AnnotatedString(labelHint),
          error = refused,
        ) {
          GlorianaTextField(
            fields.label,
            { onEdit(ShortcutEdit.SetLabel(it)) },
            Modifier.fillMaxWidth().focusRequester(focus.label),
            enabled = enabled,
            error = refused,
          )
        }
      },
      {
        val textRefusal =
          stringResource(Res.string.shortcut_refused_empty_text).takeIf { ShortcutRefusal.EmptyText in refusals }
        ShortcutTextField(page.route, fields, enabled, textRefusal, focus.text, onEdit)
      },
    ),
  )
}

@Composable
private fun ShortcutTextField(
  route: ShortcutButtonRoute,
  fields: ShortcutFields,
  enabled: Boolean,
  error: String?,
  focusRequester: FocusRequester,
  onEdit: (ShortcutEdit) -> Unit,
) {
  var edited by remember(route) { mutableStateOf(TextFieldValue(fields.text, TextRange(fields.caretIndex))) }
  val shown = if (edited.text == fields.text && edited.caretOffset() == fields.caretOffset) {
    edited
  } else {
    TextFieldValue(fields.text, TextRange(fields.caretIndex))
  }
  LabelledField(
    stringResource(Res.string.shortcut_field_text),
    hint = AnnotatedString(stringResource(Res.string.shortcut_text_hint)),
    error = error,
  ) {
    GlorianaTextField(
      rememberFieldText(shown) { edit ->
        edited = edit.after
        val caretOffset = edit.after.caretOffset()
        val newText = edit.newText
        when {
          newText != null -> onEdit(ShortcutEdit.SetText(newText, caretOffset))
          caretOffset != edit.before.caretOffset() -> onEdit(ShortcutEdit.SetCaret(caretOffset))
        }
      },
      Modifier.fillMaxWidth().focusRequester(focusRequester),
      enabled = enabled,
      error = error,
      singleLine = false,
      minLines = 3,
    )
  }
}

private fun TextFieldValue.caretOffset(): Int? = text.storedCaretOffset(text.characterOffsetAt(selection.max))

@Composable
private fun labelRefusal(refusals: Set<ShortcutRefusal>): String? = when {
  ShortcutRefusal.EmptyLabel in refusals -> stringResource(Res.string.shortcut_refused_empty_label)
  ShortcutRefusal.LongLabel in refusals -> stringResource(Res.string.shortcut_refused_long_label)
  else -> null
}

@Composable
internal fun ShortcutDeleteQuestion(work: ItemWork, label: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
  ItemDeleteQuestion(
    work,
    label,
    lines = { listOf(stringResource(Res.string.shortcut_delete_text)) },
    onConfirm = onConfirm,
    onDismiss = onDismiss,
  )
}
