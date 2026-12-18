package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.ui.components.GlorianaSnackbarHost
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.messages.show
import dev.marzahn.gloriana.ui.setup.FirstSetupScreen
import dev.marzahn.gloriana.ui.setup.SetupGate
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookMotion
import dev.marzahn.gloriana.ui.theme.Navigation

@Composable
internal fun Shell(
  navigator: ShellNavigator,
  entries: Map<Destination, List<NavEntry<NavKey>>>,
  hasSystemBack: Boolean,
  escapeKey: EscapeKey,
  messages: AppMessages,
  setupGate: SetupGate,
  modifier: Modifier = Modifier,
) {
  LeaveQuestion(navigator)
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  val density = LocalDensity.current
  val safeArea = ShellInsets.safeArea
  var windowHeightPx by remember { mutableIntStateOf(0) }
  val safeWindowHeightPx = (windowHeightPx - safeArea.getTop(density) - safeArea.getBottom(density)).coerceAtLeast(0)
  CompositionLocalProvider(
    LocalShellNavigator provides navigator,
    LocalSafeWindowHeightPx provides safeWindowHeightPx,
  ) {
    AnimatedContent(
      targetState = setupGate,
      modifier = modifier
        .fillMaxSize()
        .onSizeChanged { windowHeightPx = it.height }
        .background(GlorianaTheme.colors.canvas),
      transitionSpec = { fadeAndScale(motion, reducedMotion) },
    ) { gate ->
      when (gate) {
        SetupGate.Checking -> Unit
        SetupGate.Shown -> Box(Modifier.fillMaxSize()) {
          FirstSetupScreen(entries)
          MessagesHost(messages, navigator, Modifier.align(Alignment.BottomCenter))
        }
        SetupGate.Ended -> Destinations(navigator, entries, hasSystemBack, escapeKey, messages)
      }
    }
  }
}

@Composable
private fun rememberDestinationContent():
  @Composable (ShellNavigator, Map<Destination, List<NavEntry<NavKey>>>, Navigation, AppMessages) -> Unit =
  remember {
    movableContentOf { navigator, entries, navigation, messages ->
      DestinationContent(navigator, entries, navigation, messages, Modifier.fillMaxSize())
    }
  }

@Composable
private fun Destinations(
  navigator: ShellNavigator,
  entries: Map<Destination, List<NavEntry<NavKey>>>,
  hasSystemBack: Boolean,
  escapeKey: EscapeKey,
  messages: AppMessages,
) {
  val navigation = GlorianaTheme.widthClass.navigation
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  val shellModifier = Modifier.fillMaxSize()
  val content = rememberDestinationContent()
  when (navigation) {
    Navigation.Bar -> Column(shellModifier) {
      Box(Modifier.weight(1f).clipToBounds()) { content(navigator, entries, navigation, messages) }
      ShellNavigationBar(navigator, motion, reducedMotion)
    }
    Navigation.LabelledRail -> Row(shellModifier) {
      LabelledNavigationRail(navigator.current, navigator::select)
      Box(Modifier.weight(1f).clipToBounds()) { content(navigator, entries, navigation, messages) }
    }
    Navigation.Workbench -> Row(shellModifier) {
      WorkbenchRail(navigator.current, navigator::select)
      Box(Modifier.weight(1f)) { content(navigator, entries, navigation, messages) }
    }
  }
  NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = hasSystemBack && navigator.canLeaveToHome,
    onBackCompleted = { navigator.leaveToHomeUnlessEscape(escapeKey) },
  )
}

private fun ShellNavigator.leaveToHomeUnlessEscape(escapeKey: EscapeKey) {
  if (!escapeKey.isEscapeBack) leaveToHome()
}

private val SeekableTransitionState<Boolean>.shownInReducedMotion: Boolean
  get() = targetState && (currentState || fraction >= 1f)

@Composable
private fun ShellNavigationBar(navigator: ShellNavigator, motion: LookMotion, reducedMotion: Boolean) {
  val barState = remember { SeekableTransitionState(navigator.atRoot) }
  LaunchedEffect(navigator.atRoot) { barState.animateTo(navigator.atRoot) }
  val barTransition = rememberTransition(barState)
  if (reducedMotion) {
    if (barState.shownInReducedMotion) GlorianaNavigationBar(navigator.current, navigator::select)
  } else {
    barTransition.AnimatedVisibility(
      visible = { it },
      enter = barEnter(motion),
      exit = barExit(motion),
    ) {
      GlorianaNavigationBar(navigator.current, navigator::select)
    }
  }
}

private class DestinationInsets(val screen: ScreenInsets, val messages: WindowInsets)

@Composable
private fun insetsFor(navigation: Navigation, depth: Int): DestinationInsets = when (navigation) {
  Navigation.Bar -> {
    val screen = ScreenInsets(ShellInsets.topLevelScreen, ShellInsets.safeArea)
    DestinationInsets(screen, screen.forDepth(depth))
  }
  Navigation.LabelledRail -> {
    val besideRail = ShellInsets.besideRail
    DestinationInsets(ScreenInsets(besideRail, besideRail), besideRail)
  }
  Navigation.Workbench -> {
    val panesPadThemselves = ScreenInsets(root = WindowInsets(0), pushed = ShellInsets.workbenchDetailPaneBottom)
    DestinationInsets(panesPadThemselves, ShellInsets.besideRail)
  }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DestinationContent(
  navigator: ShellNavigator,
  entries: Map<Destination, List<NavEntry<NavKey>>>,
  navigation: Navigation,
  messages: AppMessages,
  modifier: Modifier = Modifier,
) {
  val push = rememberPushTransitions()
  val motion = GlorianaTheme.motion
  val reducedMotion = GlorianaTheme.reducedMotion
  val onWorkbench = navigation == Navigation.Workbench
  val wideDialogOverlay = navigation != Navigation.Bar
  val insets = insetsFor(navigation, navigator.depth)
  val sceneStrategies = buildList {
    if (wideDialogOverlay) add(WideDialogSceneStrategy)
    if (onWorkbench) add(ListDetailSceneStrategy)
  }
  Box(modifier) {
    AnimatedContent(
      targetState = navigator.current,
      modifier = Modifier.fillMaxSize(),
      transitionSpec = { fadeAndScale(motion, reducedMotion) },
    ) { destination ->
      val stack = entries.getValue(destination)
      val keys = navigator.stack(destination)
      require(keys.size == stack.size) { "Entries (${stack.size}) and keys (${keys.size}) differ for $destination" }
      val sharedTransitions = !onWorkbench && !reducedMotion
      val decorated = remember(stack, keys, insets.screen, sharedTransitions, wideDialogOverlay) {
        val keyed = keys.zip(stack, ::KeyedEntry)
        if (wideDialogOverlay) {
          decorateWideDialogOverlay(keyed) { depth, item -> insets.screen.wrap(item, depth, sharedTransitions) }
        } else {
          insets.screen.around(keyed, sharedTransitions)
        }
      }
      SharedTransitionLayout {
        val sharedScope = takeIf { sharedTransitions }
        CompositionLocalProvider(LocalSharedTransitionScope provides sharedScope) {
          NavDisplay(
            entries = decorated,
            sceneStrategies = sceneStrategies,
            sharedTransitionScope = sharedScope,
            transitionSpec = { push.forward() },
            popTransitionSpec = { push.backward() },
            predictivePopTransitionSpec = { push.scrubbedBackward() },
            onBack = { navigator.pop(destination) },
          )
        }
      }
    }
    MessagesHost(messages, navigator, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(insets.messages))
  }
}

@Composable
private fun MessagesHost(messages: AppMessages, navigator: ShellNavigator, modifier: Modifier = Modifier) {
  val hostState = remember { SnackbarHostState() }
  LaunchedEffect(messages, navigator) {
    messages.messages.collect { message -> hostState.show(message, navigator) }
  }
  GlorianaSnackbarHost(hostState, modifier)
}
