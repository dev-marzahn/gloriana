package dev.marzahn.gloriana.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.chats.StartChatButton
import dev.marzahn.gloriana.ui.components.BackButton
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.navigation.ShellInsets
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
private val TopRowHeight = 56.dp
private val BarHeight = 4.dp
private val PrimaryHeight = 48.dp

class SetupFrameActions(val onBack: () -> Unit, val onSkipSetup: () -> Unit, val onSkipStep: () -> Unit)

sealed interface SetupPrimary {
  data class Button(
    val label: StringResource,
    val icon: DrawableResource?,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
  ) : SetupPrimary

  data class StartChat(val characterId: Uuid, val onChatOpen: () -> Unit) : SetupPrimary
}

internal fun nextButton(onNext: () -> Unit, label: StringResource = Res.string.setup_next, enabled: Boolean = true) =
  SetupPrimary.Button(label, Res.drawable.ic_arrow_forward_20, enabled, onNext)

@Composable
internal fun SetupFrame(
  step: SetupStep?,
  actions: SetupFrameActions,
  primary: SetupPrimary?,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val compact = GlorianaTheme.widthClass.navigation == Navigation.Bar
  Box(
    modifier
      .fillMaxSize()
      .background(GlorianaTheme.colors.canvas)
      .windowInsetsPadding(ShellInsets.safeDrawingWithoutKeyboard)
      .imePadding(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      Modifier
        .fillMaxHeight()
        .fillMaxWidth()
        .then(if (compact) Modifier else Modifier.widthIn(max = ColumnWidth))
        .padding(horizontal = spacing.s16),
    ) {
      val counted = step?.takeIf { it != SetupStep.Welcome }
      TopRow(actions.onBack.takeIf { counted != null }, actions.onSkipSetup)
      counted?.let { Progress(it) }
      Column(
        Modifier
          .weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(vertical = spacing.s16),
        verticalArrangement = Arrangement.spacedBy(spacing.s16),
        content = content,
      )
      Foot(primary, actions.onSkipStep.takeIf { step?.skippable == true }, compact)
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
  Row(Modifier.fillMaxWidth().heightIn(min = TopRowHeight), verticalAlignment = Alignment.CenterVertically) {
    onBack?.let { BackButton(stringResource(Res.string.setup_back), it) }
    Spacer(Modifier.weight(1f))
    GlorianaButton(stringResource(Res.string.setup_skip_setup), onSkipSetup, kind = ButtonKind.Ghost)
  }
}

@Composable
private fun Progress(step: SetupStep) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
    Text(
      stringResource(Res.string.setup_progress, step.number, SetupStep.entries.size, stringResource(step.label)),
      style = GlorianaTheme.type.material.labelMedium,
      color = colors.textSubtle,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(BarHeight)) {
      SetupStep.entries.forEach { bar ->
        val reached = bar.ordinal <= step.ordinal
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
private fun Foot(primary: SetupPrimary?, onSkipStep: (() -> Unit)?, compact: Boolean) {
  if (primary == null && onSkipStep == null) return
  val spacing = GlorianaTheme.spacing
  val skip = @Composable { skipModifier: Modifier ->
    onSkipStep?.let {
      GlorianaButton(stringResource(Res.string.setup_skip_step), it, skipModifier, kind = ButtonKind.Ghost)
    }
  }
  if (compact) {
    Column(
      Modifier.fillMaxWidth().padding(vertical = spacing.s16),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
      primary?.let { PrimaryButton(it, Modifier.fillMaxWidth().heightIn(min = PrimaryHeight)) }
      skip(Modifier)
    }
  } else {
    Row(
      Modifier.fillMaxWidth().padding(vertical = spacing.s16),
      horizontalArrangement = Arrangement.spacedBy(spacing.s8, Alignment.End),
    ) {
      skip(Modifier)
      primary?.let { PrimaryButton(it) }
    }
  }
}

@Composable
private fun PrimaryButton(primary: SetupPrimary, modifier: Modifier = Modifier) {
  when (primary) {
    is SetupPrimary.Button -> GlorianaButton(
      stringResource(primary.label),
      primary.onClick,
      modifier,
      kind = ButtonKind.Primary,
      icon = primary.icon,
      enabled = primary.enabled,
    )
    is SetupPrimary.StartChat -> StartChatButton(primary.characterId, modifier, primary.onChatOpen)
  }
}
