package dev.marzahn.gloriana.ui.connections

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.MetaText
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageExit
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.PinnedActions
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SaveButton
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.textWith
import dev.marzahn.gloriana.ui.itempages.CloseSessionOffScreen
import dev.marzahn.gloriana.ui.itempages.CloseWhenGone
import dev.marzahn.gloriana.ui.itempages.GuardLeaving
import dev.marzahn.gloriana.ui.itempages.LeaveCopy
import dev.marzahn.gloriana.ui.itempages.NewItemLeaveCopy
import dev.marzahn.gloriana.ui.itempages.NewItemMessage
import dev.marzahn.gloriana.ui.itempages.PageLeaving
import dev.marzahn.gloriana.ui.itempages.leaveCopy
import dev.marzahn.gloriana.ui.lists.DefaultAndDeleteMenu
import dev.marzahn.gloriana.ui.lists.ItemWorkNotes
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.connection_error
import dev.marzahn.gloriana.ui.resources.connection_error_detail
import dev.marzahn.gloriana.ui.resources.discard_new_connection
import dev.marzahn.gloriana.ui.resources.discard_title
import dev.marzahn.gloriana.ui.resources.followed_by_dot
import dev.marzahn.gloriana.ui.resources.ic_check_circle_20
import dev.marzahn.gloriana.ui.resources.ic_hub
import dev.marzahn.gloriana.ui.resources.ic_science_20
import dev.marzahn.gloriana.ui.resources.new_connection
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.quit_name_new_connection
import dev.marzahn.gloriana.ui.resources.test
import dev.marzahn.gloriana.ui.resources.test_failed
import dev.marzahn.gloriana.ui.resources.test_passed
import dev.marzahn.gloriana.ui.resources.testing
import dev.marzahn.gloriana.ui.resources.this_connection
import dev.marzahn.gloriana.ui.text.withOneDecimal
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.fadeInLayout
import dev.marzahn.gloriana.ui.theme.fadeOutLayout
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.DurationUnit

private const val REPLY_LINES = 2

class ConnectionPageActions(val onBack: () -> Unit, val onIntent: (PageIntent) -> Unit)

class FocusRequesters {
  private val requesters = mutableMapOf<FormField, FocusRequester>()

  fun of(field: FormField): FocusRequester = requesters.getOrPut(field) { FocusRequester() }
}

@Composable
fun ConnectionScreen(route: ConnectionRoute, modifier: Modifier = Modifier) {
  val viewModel: ConnectionViewModel = koinViewModel()
  val sessions: ConnectionSessions = koinInject()
  val navigator = LocalShellNavigator.current
  val focus = remember { FocusRequesters() }
  val stack = route.from.destination
  val actions = ConnectionPageActions(onBack = { navigator.pop(stack) }, onIntent = viewModel::on)
  val back = route.from.back(actions.onBack)
  val foldState = rememberConnectionFolds(route)
  val folds = foldState.takeIf { back.exit is PageExit.To }
  val currentFolds by rememberUpdatedState(folds)
  SideEffect(viewModel, route) { viewModel.show(route) }
  CloseSessionOffScreen(route) {
    if (route is ConnectionRoute.Saved) sessions.storedWork.closed(route.id)
  }
  LaunchedEffect(viewModel) {
    viewModel.events.collect { event ->
      when (event) {
        is PageEvent.Focus -> {
          if (currentFolds?.unfoldFor(event.field) == true) withFrameNanos {}
          focus.of(event.field).requestFocus()
        }
        is PageEvent.Saved -> navigator.replaceWithoutAsking(stack, shown = route, with = event.route)
        PageEvent.UsedInChat -> {
          navigator.closeWithoutAsking(stack, route)
          navigator.select(Destination.Chats)
        }
      }
    }
  }
  val state by viewModel.state.collectAsStateWithLifecycle()
  CloseWhenGone(stack, route, gone = state == ConnectionPageState.Gone)
  val shown = when (val current = state) {
    is ConnectionPageState.Shown -> current
    ConnectionPageState.Loading, ConnectionPageState.CouldNotLoad, ConnectionPageState.Gone -> null
  }
  GuardLeaving(
    route,
    PageLeaving(
      copy = shown?.let { connectionLeaveCopy(it) },
      losesEdits = viewModel::losesEditsOnLeave,
      discard = { viewModel.on(PageIntent.Discard) },
    ),
  )
  ConnectionContent(state, back, actions, focus, folds, modifier)
  shown?.let { PageSheets(it, viewModel::on) }
}

private val NewConnectionLeaveCopy = NewItemLeaveCopy(
  Res.string.discard_title,
  NewItemMessage.Fixed(Res.string.discard_new_connection),
  Res.string.quit_name_new_connection,
)

@Composable
private fun connectionLeaveCopy(page: ConnectionPageState.Shown): LeaveCopy {
  val shownName = page.form.name.trim().ifEmpty { page.saved?.fields?.name.orEmpty() }
  return leaveCopy(savedName = shownName.ifEmpty { null }, typedName = "", NewConnectionLeaveCopy)
}

@Composable
internal fun ConnectionContent(
  state: ConnectionPageState,
  back: PageBack,
  actions: ConnectionPageActions,
  focus: FocusRequesters,
  folds: ConnectionPanelFolds?,
  modifier: Modifier = Modifier,
) {
  val shown = state as? ConnectionPageState.Shown
  DetailPage(
    back = back,
    modifier = modifier,
    header = shown?.let { page -> { Header(page) } },
    headerActions = shown?.let { page ->
      {
        if (page.saved != null) {
          DefaultAndDeleteMenu(
            page.saved.fields.name,
            page.isDefault,
            DefaultDeletion.Allowed,
            onMakeDefault = { actions.onIntent(PageIntent.MakeDefault) },
            onDelete = { actions.onIntent(PageIntent.AskToDelete) },
          )
        }
      }
    },
    pinnedActions = shown?.let { page ->
      PinnedActions(page.outcomeKey()) {
        ActionsRow(page, actions.onIntent)
      }
    },
  ) {
    when (state) {
      ConnectionPageState.Loading, ConnectionPageState.Gone -> DetailSkeleton(SkeletonHeader.Tile, buttons = 2)
      ConnectionPageState.CouldNotLoad ->
        RetryNote(stringResource(Res.string.connection_error), Res.string.connection_error_detail) {
          actions.onIntent(PageIntent.Retry)
        }
      is ConnectionPageState.Shown -> {
        OutcomeSlot(state, actions.onIntent)
        ConnectionPanels(state, FormEditing(state, focus, actions.onIntent), folds = folds)
      }
    }
  }
}

private data class ConnectionNoticeKey(
  val test: TestOutcome?,
  val note: PageNote?,
  val notDeleted: NotDeleted?,
  val notMadeDefault: Boolean,
)

private fun ConnectionPageState.Shown.outcomeKey(): ConnectionNoticeKey? =
  if (showsOutcome) ConnectionNoticeKey(test, note, work.notDeleted, work.notMadeDefault) else null

@Composable
private fun OutcomeSlot(page: ConnectionPageState.Shown, onIntent: (PageIntent) -> Unit) {
  val motion = GlorianaTheme.motion
  Column(Modifier.animateContentSize(motion.spatial.default.spec())) {
    AnimatedVisibility(page.showsOutcome, enter = motion.fadeInLayout(), exit = motion.fadeOutLayout()) {
      Box(Modifier.padding(bottom = GlorianaTheme.spacing.s8)) { Outcome(page, onIntent) }
    }
  }
}

@Composable
private fun Header(page: ConnectionPageState.Shown) {
  val saved = page.saved
  DetailHeader(
    Res.drawable.ic_hub,
    name = PageName.of(
      page.form.name.ifBlank { saved?.fields?.name.orEmpty() },
      placeholder = stringResource(Res.string.new_connection),
    ),
    shared = saved?.id?.let(SharedItem::connection),
    meta = {
      val pieces = saved?.let {
        listOf(
          stringResource(Res.string.followed_by_dot, stringResource(it.fields.format.label)),
          hostOf(it.fields.baseUrl),
        )
      } ?: listOf(stringResource(Res.string.not_saved_yet))
      pieces.forEach { piece -> MetaText(piece) }
      DefaultMark(page.showDefaultMark)
    },
  )
}

@Composable
private fun ActionsRow(page: ConnectionPageState.Shown, onIntent: (PageIntent) -> Unit) {
  val testing = page.activity == PageActivity.Testing
  SaveButton(page.unsaved.isSaving, page.canSave, { onIntent(PageIntent.Save) })
  GlorianaButton(
    stringResource(if (testing) Res.string.testing else Res.string.test),
    { onIntent(PageIntent.Test) },
    icon = Res.drawable.ic_science_20,
    enabled = page.isIdle,
    running = testing,
  )
}

@Composable
private fun Outcome(page: ConnectionPageState.Shown, onIntent: (PageIntent) -> Unit) {
  val name = page.form.name.trim().ifEmpty { stringResource(Res.string.this_connection) }
  val note = page.note
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    ItemWorkNotes(
      page.work,
      name,
      DefaultDeletion.Allowed,
      onMakeDefault = { onIntent(PageIntent.MakeDefault) },
      onAskToDelete = { onIntent(PageIntent.AskToDelete) },
    )
    if (note != null) NoteCard { NoteLine(note.text(name)) } else TestResult(page.test)
  }
}

@Composable
internal fun TestResult(test: TestOutcome?) {
  when (test) {
    is TestOutcome.Passed ->
      PassedBox(
        stringResource(Res.string.test_passed, withOneDecimal(test.took.toDouble(DurationUnit.SECONDS)), test.reply),
      )
    is TestOutcome.Failed -> NoteCard {
      NoteLine(
        boldThenPlain(
          textWith(Res.string.test_failed, test.failure.reason()),
          test.failure.details(StepFor.Test),
        ),
      )
    }
    null -> Unit
  }
}

@Composable
private fun PassedBox(text: String) {
  InfoCard(Res.drawable.ic_check_circle_20) {
    Text(
      text,
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.text,
      maxLines = REPLY_LINES,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
