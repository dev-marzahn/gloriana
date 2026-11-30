package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.ui.components.GlorianaSnackbarHost
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.setup.FirstSetupScreen
import dev.marzahn.gloriana.ui.setup.SetupGate
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookMotion
import dev.marzahn.gloriana.ui.theme.Navigation

private val PushDistance = 30.dp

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
  CompositionLocalProvider(LocalShellNavigator provides navigator) {
    AnimatedContent(
      targetState = setupGate,
      modifier = modifier.fillMaxSize().background(GlorianaTheme.colors.canvas),
      transitionSpec = { fadeIn(motion.fadeThroughIn.tween()) togetherWith fadeOut(motion.fadeThroughOut.tween()) },
    ) { gate ->
      when (gate) {
        SetupGate.Checking -> Unit
        SetupGate.Shown -> Box(Modifier.fillMaxSize()) {
          val pushed = navigator.pushedPages(Destination.Settings).size
          FirstSetupScreen(entries.getValue(Destination.Settings).takeLast(pushed))
          MessagesHost(messages, navigator, Modifier.align(Alignment.BottomCenter))
        }
        SetupGate.Ended -> Destinations(navigator, entries, hasSystemBack, escapeKey, messages)
      }
    }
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
  val shellModifier = Modifier.fillMaxSize()
  when (navigation) {
    Navigation.Bar -> Column(shellModifier) {
      val insets = ScreenInsets(ShellInsets.topLevelScreen, ShellInsets.safeArea)
      val messagesInsets = insets.forDepth(navigator.depth)
      DestinationContent(navigator, entries, navigation, messages, insets, messagesInsets, Modifier.weight(1f))
      if (navigator.atRoot) GlorianaNavigationBar(navigator.current, navigator::select)
    }
    Navigation.LabelledRail -> Row(shellModifier) {
      LabelledNavigationRail(navigator.current, navigator::select)
      val besideRail = ShellInsets.besideRail
      val insets = ScreenInsets(besideRail, besideRail)
      DestinationContent(navigator, entries, navigation, messages, insets, besideRail, Modifier.weight(1f))
    }
    Navigation.Workbench -> Row(shellModifier) {
      WorkbenchRail(navigator.current, navigator::select)
      val panesPadThemselves = ScreenInsets(root = WindowInsets(0), pushed = ShellInsets.workbenchDetailPaneBottom)
      val besideRail = ShellInsets.besideRail
      DestinationContent(navigator, entries, navigation, messages, panesPadThemselves, besideRail, Modifier.weight(1f))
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

@Composable
private fun DestinationContent(
  navigator: ShellNavigator,
  entries: Map<Destination, List<NavEntry<NavKey>>>,
  navigation: Navigation,
  messages: AppMessages,
  insets: ScreenInsets,
  messagesInsets: WindowInsets,
  modifier: Modifier = Modifier,
) {
  val push = rememberPushTransitions()
  val motion = GlorianaTheme.motion
  val sceneStrategies = if (navigation == Navigation.Workbench) listOf(ListDetailSceneStrategy) else emptyList()
  Box(modifier) {
    AnimatedContent(
      targetState = navigator.current,
      modifier = Modifier.fillMaxSize(),
      transitionSpec = { fadeIn(motion.fadeThroughIn.tween()) togetherWith fadeOut(motion.fadeThroughOut.tween()) },
    ) { destination ->
      val stack = entries.getValue(destination)
      NavDisplay(
        entries = remember(stack, insets) { insets.around(stack) },
        sceneStrategies = sceneStrategies,
        transitionSpec = { push.forward() },
        popTransitionSpec = { push.backward() },
        predictivePopTransitionSpec = { push.scrubbedBackward() },
        onBack = { navigator.pop(destination) },
      )
    }
    MessagesHost(messages, navigator, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(messagesInsets))
  }
}

@Composable
private fun MessagesHost(messages: AppMessages, navigator: ShellNavigator, modifier: Modifier = Modifier) {
  val hostState = remember { SnackbarHostState() }
  LaunchedEffect(messages, navigator) {
    messages.messages.collect { message ->
      val result = hostState.showSnackbar(message.text, message.action?.label)
      if (result == SnackbarResult.ActionPerformed) message.action?.perform(navigator)
    }
  }
  GlorianaSnackbarHost(hostState, modifier)
}

internal class PushTransitions(distancePx: Int, direction: LayoutDirection, motion: LookMotion) {
  private val towardEnd = if (direction == LayoutDirection.Ltr) distancePx else -distancePx
  private val enter = motion.enter
  private val exit = motion.exit
  private val linear: FiniteAnimationSpec<IntOffset> = tween(motion.exit.durationMillis, easing = LinearEasing)
  private val linearFade: FiniteAnimationSpec<Float> = tween(motion.exit.durationMillis, easing = LinearEasing)

  fun forward(): ContentTransform =
    (slideInHorizontally(enter.tween()) { towardEnd } + fadeIn(enter.tween())) togetherWith
      (slideOutHorizontally(exit.tween()) { -towardEnd } + fadeOut(exit.tween()))

  fun backward(): ContentTransform =
    (slideInHorizontally(enter.tween()) { -towardEnd } + fadeIn(enter.tween())) togetherWith
      (slideOutHorizontally(exit.tween()) { towardEnd } + fadeOut(exit.tween()))

  fun scrubbedBackward(): ContentTransform =
    (slideInHorizontally(linear) { -towardEnd } + fadeIn(linearFade)) togetherWith
      (slideOutHorizontally(linear) { towardEnd } + fadeOut(linearFade))
}

@Composable
internal fun rememberPushTransitions(): PushTransitions {
  val distancePx = with(LocalDensity.current) { PushDistance.roundToPx() }
  val direction = LocalLayoutDirection.current
  val motion = GlorianaTheme.motion
  return remember(distancePx, direction, motion) { PushTransitions(distancePx, direction, motion) }
}
