package dev.marzahn.gloriana.ui.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.characters.showLibrary
import dev.marzahn.gloriana.ui.characters.writeCharacter
import dev.marzahn.gloriana.ui.components.BackButtonShown
import dev.marzahn.gloriana.ui.components.ErrorNote
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageExit
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.NewConnectionStart
import dev.marzahn.gloriana.ui.files.rememberFilePicker
import dev.marzahn.gloriana.ui.library.AlreadyInLibrarySheet
import dev.marzahn.gloriana.ui.library.CardFiles
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.LocalPageBack
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.closePushedPagesWithoutAsking
import dev.marzahn.gloriana.ui.navigation.pushedPages
import dev.marzahn.gloriana.ui.navigation.rememberPushTransitions
import dev.marzahn.gloriana.ui.navigation.replaceTop
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_setup
import dev.marzahn.gloriana.ui.resources.setup_not_loaded
import dev.marzahn.gloriana.ui.resources.setup_skip_setup
import dev.marzahn.gloriana.ui.state.rememberSaveableViewModelStoreOwner
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private data object SetupKey : NavKey

private val SetupPushedDestinations = listOf(Destination.Library, Destination.Settings)

private fun backToSetup(skipSetup: () -> Unit): @Composable (onBack: () -> Unit) -> PageBack = { onBack ->
  PageBack(
    stringResource(Res.string.back_to_setup),
    onBack,
    BackButtonShown.OnEveryWidth,
    PageExit.To(stringResource(Res.string.setup_skip_setup), skipSetup),
  )
}

private fun ShellNavigator.closeSetupPages() {
  SetupPushedDestinations.forEach(::closePushedPagesWithoutAsking)
}

private fun SetupViewModel.skip(navigator: ShellNavigator) {
  navigator.closeSetupPages()
  navigator.select(Destination.Chats)
  end()
}

private fun SetupViewModel.goIntoApp(navigator: ShellNavigator) {
  navigator.closeSetupPages()
  navigator.showLibrary()
  end()
}

@Composable
internal fun FirstSetupScreen(
  entries: Map<Destination, List<NavEntry<NavKey>>>,
  messages: SnackbarHostState,
  modifier: Modifier = Modifier,
) {
  CompositionLocalProvider(LocalViewModelStoreOwner provides rememberSaveableViewModelStoreOwner()) {
    SetupPages(entries, messages, modifier)
  }
}

@Composable
private fun SetupPages(
  entries: Map<Destination, List<NavEntry<NavKey>>>,
  messages: SnackbarHostState,
  modifier: Modifier = Modifier,
) {
  val viewModel: SetupViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  val pushedDestination =
    SetupPushedDestinations.firstOrNull { navigator.pushedPages(it).isNotEmpty() } ?: SetupPushedDestinations.first()
  val pushedPages = entries.getValue(pushedDestination).takeLast(navigator.pushedPages(pushedDestination).size)
  val state by viewModel.state.collectAsStateWithLifecycle()
  val step = (state as? SetupState.Shown)?.step
  LaunchedEffect(viewModel) { viewModel.keepImportsOnTheSetup() }
  CloseConnectionPagesWhenLeaving(step, navigator)
  NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = step != null && step != SetupStep.Welcome && pushedPages.isEmpty(),
    onBackCompleted = { viewModel.on(SetupIntent.Back) },
  )
  val push = rememberPushTransitions()
  val setupEntry = NavEntry<NavKey>(SetupKey) { SetupSteps(state, viewModel) }
  val back = remember(viewModel, navigator) { backToSetup { viewModel.skip(navigator) } }
  CompositionLocalProvider(LocalPageBack provides back) {
    SetupWithMessages(messages, modifier.windowInsetsPadding(ShellInsets.safeArea)) {
      NavDisplay(
        entries = listOf(setupEntry) + pushedPages,
        transitionSpec = { push.forward() },
        popTransitionSpec = { push.backward() },
        predictivePopTransitionSpec = { push.scrubbedBackward() },
        onBack = { navigator.pop(pushedDestination) },
      )
    }
  }
}

@Composable
private fun CloseConnectionPagesWhenLeaving(step: SetupStep?, navigator: ShellNavigator) {
  val stepBefore = remember { mutableStateOf<SetupStep?>(null) }
  SideEffect(step) {
    val leftConnection = stepBefore.value == SetupStep.Connection && step != null && step != SetupStep.Connection
    if (leftConnection) navigator.closePushedPagesWithoutAsking(Destination.Settings)
    if (step != null) stepBefore.value = step
  }
}

@Composable
private fun SetupSteps(state: SetupState, viewModel: SetupViewModel) {
  val navigator = LocalShellNavigator.current
  val actions = SetupFrameActions(
    onBack = { viewModel.on(SetupIntent.Back) },
    onSkipSetup = { viewModel.skip(navigator) },
    onSkipStep = { viewModel.on(SetupIntent.SkipStep) },
  )
  val shown = when (state) {
    SetupState.Loading -> return Box(Modifier.fillMaxSize().background(GlorianaTheme.colors.canvas))
    SetupState.CouldNotLoad -> return SetupFrame(step = null, actions, primary = null) {
      ErrorNote(stringResource(Res.string.setup_not_loaded), onRetry = { viewModel.on(SetupIntent.Retry) })
    }
    is SetupState.Shown -> state
  }
  val ids: IdFactory = koinInject()
  val picker = rememberFilePicker(CardFiles, viewModel::import)
  val writeCharacter = { navigator.writeCharacter(ids, from = LibraryPageFrom.Setup) }
  val push = rememberPushTransitions()
  AnimatedContent(
    shown,
    contentKey = { it.step },
    transitionSpec = { if (targetState.step > initialState.step) push.forward() else push.backward() },
  ) { current ->
    when (current.step) {
      SetupStep.Welcome -> WelcomeStep(current, viewModel::on, actions)
      SetupStep.Connection -> ConnectionStep(current, viewModel::on, { navigator.openNewConnection(it, ids) }, actions)
      SetupStep.Character -> CharacterStep(
        current,
        viewModel::on,
        CharacterStepActions(picker, viewModel::dismissNote, writeCharacter),
        actions,
      )
      SetupStep.You -> YouStep(current, viewModel::on, actions)
      SetupStep.FirstChat -> FirstChatStep(
        current,
        viewModel::on,
        viewModel::end,
        actions,
        writeCharacter,
        onGoIntoApp = { viewModel.goIntoApp(navigator) },
      )
    }
  }
  shown.imports.question?.takeIf { it.showing }?.let { AlreadyInLibrarySheet(it.question, viewModel::answer) }
}

private fun ShellNavigator.openNewConnection(start: NewConnectionStart, ids: IdFactory) =
  replaceTop(Destination.Settings, ConnectionRoute.New(start, Opening.fresh(ids)))
