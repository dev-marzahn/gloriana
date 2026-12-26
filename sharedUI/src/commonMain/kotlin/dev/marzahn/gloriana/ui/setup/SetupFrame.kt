package dev.marzahn.gloriana.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.chats.StartChatButton
import dev.marzahn.gloriana.ui.components.BackButton
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.FormScope
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaSnackbarHost
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.setup_back
import dev.marzahn.gloriana.ui.resources.setup_next
import dev.marzahn.gloriana.ui.resources.setup_progress
import dev.marzahn.gloriana.ui.resources.setup_skip_setup
import dev.marzahn.gloriana.ui.resources.setup_skip_step
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val ColumnWidth = 480.dp
private val TopRowHeight = 48.dp
private val BarHeight = 4.dp
private val PrimaryHeight = 48.dp

private val HighestFootTop = HorizontalAlignmentLine(::minOf)

private fun Modifier.reportFootTopToSnackbar() = layout { measurable, constraints ->
  val foot = measurable.measure(constraints)
  layout(foot.width, foot.height, mapOf(HighestFootTop to 0)) { foot.place(0, 0) }
}

@Composable
internal fun SetupWithMessages(
  messages: SnackbarHostState,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val compact = GlorianaTheme.widthClass.navigation == Navigation.Bar
  Layout(
    modifier = modifier.fillMaxSize(),
    contents = listOf(content, { GlorianaSnackbarHost(messages) }),
  ) { (pageStack, snackbarHost), constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val pages = pageStack.map { it.measure(constraints) }
    val hostBottom = pages.fold(height) { bottom, page ->
      val footTop = page[HighestFootTop]
      if (footTop == AlignmentLine.Unspecified) bottom else footTop.coerceIn(0, bottom)
    }
    val hostWidth = if (compact) width else minOf(width, ColumnWidth.roundToPx())
    val host = snackbarHost.single().measure(
      constraints.copy(minWidth = hostWidth, maxWidth = hostWidth, minHeight = 0, maxHeight = hostBottom),
    )
    layout(width, height) {
      pages.forEach { it.place(0, 0) }
      host.place((width - host.width) / 2, hostBottom - host.height)
    }
  }
}

class SetupFrameActions(val onBack: () -> Unit, val onSkipSetup: () -> Unit, val onSkipStep: () -> Unit)

sealed interface SetupPrimary {
  data class Button(
    val label: StringResource,
    val icon: DrawableResource?,
    val enabled: Boolean = true,
    val running: Boolean = false,
    val onClick: () -> Unit,
  ) : SetupPrimary

  data class StartChat(val characterId: Uuid, val onChatOpen: () -> Unit) : SetupPrimary
}

internal fun nextButton(onNext: () -> Unit, label: StringResource = Res.string.setup_next, running: Boolean = false) =
  SetupPrimary.Button(label, Res.drawable.ic_arrow_forward_20, enabled = !running, running, onNext)

@Composable
internal fun SetupFrame(
  step: SetupStep?,
  actions: SetupFrameActions,
  primary: SetupPrimary?,
  modifier: Modifier = Modifier,
  secondary: SetupPrimary.Button? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val compact = GlorianaTheme.widthClass.navigation == Navigation.Bar
  FormScope {
    Box(
      modifier
        .fillMaxSize()
        .background(GlorianaTheme.colors.canvas)
        .imePadding(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        Modifier
          .fillMaxHeight()
          .then(if (compact) Modifier else Modifier.widthIn(max = ColumnWidth))
          .fillMaxWidth()
          .padding(horizontal = GlorianaTheme.gutter),
      ) {
        val progress = step?.progress
        TopRow(actions.onBack.takeIf { progress != null }, actions.onSkipSetup)
        progress?.let { Progress(it) }
        Column(
          Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = spacing.s16),
          verticalArrangement = Arrangement.spacedBy(spacing.s16),
          content = content,
        )
        Box(Modifier.reportFootTopToSnackbar()) {
          Foot(primary, secondary, actions.onSkipStep.takeIf { step?.skippable == true }, compact)
        }
      }
    }
  }
}

@Composable
internal fun SetupHeading(title: String, line: String?) {
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    Text(title, style = type.headlineLarge, color = colors.text)
    if (line != null) Text(line, style = type.bodyLarge, color = colors.textMuted)
  }
}

@Composable
private fun TopRow(onBack: (() -> Unit)?, onSkipSetup: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = TopRowHeight),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.weight(1f)) {
      if (onBack != null) {
        val back = stringResource(Res.string.setup_back)
        BackButton(back, onBack, spokenLabel = back)
      }
    }
    GlorianaButton(stringResource(Res.string.setup_skip_setup), onSkipSetup, kind = ButtonKind.Ghost)
  }
}

@Composable
private fun Progress(progress: StepProgress) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
    Text(
      stringResource(Res.string.setup_progress, progress.number, progress.total, stringResource(progress.label)),
      style = GlorianaTheme.type.material.labelMedium,
      color = colors.textSubtle,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(BarHeight)) {
      for (index in 1..progress.total) {
        val reached = index <= progress.number
        Box(
          Modifier
            .weight(1f)
            .height(BarHeight)
            .background(if (reached) colors.textMuted else colors.surface3, GlorianaTheme.shapes.pill),
        )
      }
    }
  }
}

@Composable
private fun Foot(
  primary: SetupPrimary?,
  secondary: SetupPrimary.Button?,
  onSkipStep: (() -> Unit)?,
  compact: Boolean,
) {
  if (primary == null && secondary == null && onSkipStep == null) return
  val spacing = GlorianaTheme.spacing
  val skip: @Composable () -> Unit = {
    if (onSkipStep != null) {
      GlorianaButton(stringResource(Res.string.setup_skip_step), onSkipStep, kind = ButtonKind.Ghost)
    }
  }
  if (compact || secondary != null) {
    Column(
      Modifier.fillMaxWidth().padding(vertical = spacing.s16),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
      primary?.let { PrimaryButton(it, Modifier.fillMaxWidth().heightIn(min = PrimaryHeight)) }
      secondary?.let {
        SetupActionButton(it, ButtonKind.Secondary, Modifier.fillMaxWidth().heightIn(min = PrimaryHeight))
      }
      skip()
    }
  } else {
    Row(
      Modifier.fillMaxWidth().padding(vertical = spacing.s16),
      horizontalArrangement = Arrangement.spacedBy(spacing.s8, Alignment.End),
    ) {
      skip()
      primary?.let { PrimaryButton(it) }
    }
  }
}

@Composable
private fun PrimaryButton(primary: SetupPrimary, modifier: Modifier = Modifier) {
  when (primary) {
    is SetupPrimary.Button -> SetupActionButton(primary, ButtonKind.Primary, modifier)
    is SetupPrimary.StartChat -> StartChatButton(primary.characterId, modifier, primary.onChatOpen)
  }
}

@Composable
private fun SetupActionButton(button: SetupPrimary.Button, kind: ButtonKind, modifier: Modifier = Modifier) {
  GlorianaButton(
    stringResource(button.label),
    button.onClick,
    modifier,
    kind = kind,
    icon = button.icon,
    enabled = button.enabled,
    running = button.running,
  )
}
