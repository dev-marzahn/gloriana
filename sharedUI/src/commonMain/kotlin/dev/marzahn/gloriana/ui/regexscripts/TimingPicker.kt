package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.regexscripts.RegexTiming
import dev.marzahn.gloriana.ui.characters.FocusFirstForKeyboard
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ChoiceRow
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaRadioButton
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.RowDivider
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.library.SheetButtons
import dev.marzahn.gloriana.ui.library.SheetTitle
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_drop_down
import dev.marzahn.gloriana.ui.resources.ic_edit_note_20
import dev.marzahn.gloriana.ui.resources.ic_move_to_inbox_20
import dev.marzahn.gloriana.ui.resources.ic_send_20
import dev.marzahn.gloriana.ui.resources.ic_sync_alt
import dev.marzahn.gloriana.ui.resources.ic_visibility
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.regex_replacement_new
import dev.marzahn.gloriana.ui.resources.regex_timing
import dev.marzahn.gloriana.ui.resources.regex_timing_confirm_keep
import dev.marzahn.gloriana.ui.resources.regex_timing_confirm_receive
import dev.marzahn.gloriana.ui.resources.regex_timing_confirm_receive_edit
import dev.marzahn.gloriana.ui.resources.regex_timing_confirm_rewrite
import dev.marzahn.gloriana.ui.resources.regex_timing_confirm_title
import dev.marzahn.gloriana.ui.resources.regex_timing_display
import dev.marzahn.gloriana.ui.resources.regex_timing_display_line
import dev.marzahn.gloriana.ui.resources.regex_timing_display_short
import dev.marzahn.gloriana.ui.resources.regex_timing_group_permanent
import dev.marzahn.gloriana.ui.resources.regex_timing_group_safe
import dev.marzahn.gloriana.ui.resources.regex_timing_hint_permanent
import dev.marzahn.gloriana.ui.resources.regex_timing_hint_safe
import dev.marzahn.gloriana.ui.resources.regex_timing_permanent_warning_body
import dev.marzahn.gloriana.ui.resources.regex_timing_permanent_warning_lead
import dev.marzahn.gloriana.ui.resources.regex_timing_picker_subtitle
import dev.marzahn.gloriana.ui.resources.regex_timing_receive
import dev.marzahn.gloriana.ui.resources.regex_timing_receive_and_edit
import dev.marzahn.gloriana.ui.resources.regex_timing_receive_and_edit_line
import dev.marzahn.gloriana.ui.resources.regex_timing_receive_line
import dev.marzahn.gloriana.ui.resources.regex_timing_receive_short
import dev.marzahn.gloriana.ui.resources.regex_timing_send
import dev.marzahn.gloriana.ui.resources.regex_timing_send_and_display
import dev.marzahn.gloriana.ui.resources.regex_timing_send_and_display_line
import dev.marzahn.gloriana.ui.resources.regex_timing_send_and_display_short
import dev.marzahn.gloriana.ui.resources.regex_timing_send_line
import dev.marzahn.gloriana.ui.resources.regex_timing_send_short
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val TimingFieldHeight = 56.dp
private val TimingFieldIconSize = 20.dp
private val WarningInlineIconSize = 14.dp
private val FieldBorderWidth = 1.dp

private val SafeTimings = listOf(RegexTiming.Display, RegexTiming.Send, RegexTiming.SendAndDisplay)
private val PermanentTimings = listOf(RegexTiming.Receive, RegexTiming.ReceiveAndEdit)

internal val RegexTiming.icon: DrawableResource
  get() = when (this) {
    RegexTiming.Display -> Res.drawable.ic_visibility
    RegexTiming.Send -> Res.drawable.ic_send_20
    RegexTiming.SendAndDisplay -> Res.drawable.ic_sync_alt
    RegexTiming.Receive -> Res.drawable.ic_move_to_inbox_20
    RegexTiming.ReceiveAndEdit -> Res.drawable.ic_edit_note_20
  }

internal val RegexTiming.label: StringResource
  get() = when (this) {
    RegexTiming.Display -> Res.string.regex_timing_display
    RegexTiming.Send -> Res.string.regex_timing_send
    RegexTiming.SendAndDisplay -> Res.string.regex_timing_send_and_display
    RegexTiming.Receive -> Res.string.regex_timing_receive
    RegexTiming.ReceiveAndEdit -> Res.string.regex_timing_receive_and_edit
  }

internal val RegexTiming.shortLine: StringResource
  get() = when (this) {
    RegexTiming.Display -> Res.string.regex_timing_display_short
    RegexTiming.Send -> Res.string.regex_timing_send_short
    RegexTiming.SendAndDisplay -> Res.string.regex_timing_send_and_display_short
    RegexTiming.Receive, RegexTiming.ReceiveAndEdit -> Res.string.regex_timing_receive_short
  }

internal val RegexTiming.pickerLine: StringResource
  get() = when (this) {
    RegexTiming.Display -> Res.string.regex_timing_display_line
    RegexTiming.Send -> Res.string.regex_timing_send_line
    RegexTiming.SendAndDisplay -> Res.string.regex_timing_send_and_display_line
    RegexTiming.Receive -> Res.string.regex_timing_receive_line
    RegexTiming.ReceiveAndEdit -> Res.string.regex_timing_receive_and_edit_line
  }

@Composable
internal fun TimingField(
  timing: RegexTiming,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shapes = GlorianaTheme.shapes
  val hintRes = if (timing.isPermanent) Res.string.regex_timing_hint_permanent else Res.string.regex_timing_hint_safe
  LabelledField(stringResource(Res.string.regex_timing), modifier, hint = AnnotatedString(stringResource(hintRes))) {
    Row(
      Modifier
        .fillMaxWidth()
        .heightIn(min = TimingFieldHeight)
        .background(colors.raised, shapes.control)
        .border(FieldBorderWidth, colors.border.disabledUnless(enabled), shapes.control)
        .tappable(shapes.control, enabled = enabled, onClick = onClick)
        .padding(horizontal = spacing.s12, vertical = spacing.s8),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
      Icon(
        painterResource(timing.icon),
        contentDescription = null,
        modifier = Modifier.size(TimingFieldIconSize),
        tint = colors.textMuted.disabledUnless(enabled),
      )
      TimingFieldText(timing, enabled, Modifier.weight(1f))
      Icon(painterResource(Res.drawable.ic_arrow_drop_down), null, tint = colors.textMuted.disabledUnless(enabled))
    }
  }
}

@Composable
private fun TimingFieldText(timing: RegexTiming, enabled: Boolean, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Column(modifier) {
    Text(
      stringResource(timing.label),
      style = type.bodyLarge,
      color = colors.text.disabledUnless(enabled),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      if (timing.isPermanent) {
        Icon(
          painterResource(Res.drawable.ic_warning),
          contentDescription = null,
          modifier = Modifier.size(WarningInlineIconSize),
          tint = colors.textMuted.disabledUnless(enabled),
        )
      }
      Text(
        stringResource(timing.shortLine),
        style = type.bodyMedium,
        color = colors.textMuted.disabledUnless(enabled),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
internal fun TimingPickerDialog(
  current: RegexTiming,
  replacementName: String,
  onSelect: (RegexTiming) -> Unit,
  onDismiss: () -> Unit,
) {
  var pendingPermanent by rememberSaveable { mutableStateOf<RegexTiming?>(null) }
  val shownName = replacementName.trim().ifEmpty { stringResource(Res.string.regex_replacement_new) }
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val choose = { picked: RegexTiming ->
    if (picked.isPermanent && !current.isPermanent) {
      pendingPermanent = picked
    } else {
      onSelect(picked)
      onDismiss()
    }
  }
  GlorianaSheet(onDismiss) {
    SheetTitle(stringResource(Res.string.regex_timing))
    Text(
      stringResource(Res.string.regex_timing_picker_subtitle, shownName),
      Modifier.padding(bottom = spacing.s16),
      style = type.bodyMedium,
      color = colors.textMuted,
    )
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
      GroupLabel(stringResource(Res.string.regex_timing_group_safe), 0.dp)
      SafeTimings.forEach { timing ->
        TimingOptionRow(timing, selected = timing == current) { choose(timing) }
      }
      RowDivider(Modifier.padding(vertical = spacing.s8))
      GroupLabel(stringResource(Res.string.regex_timing_group_permanent), 0.dp)
      PermanentWarningLine()
      PermanentTimings.forEach { timing ->
        TimingOptionRow(timing, selected = timing == current) { choose(timing) }
      }
    }
  }
  pendingPermanent?.let { candidate ->
    PermanentTimingConfirmDialog(
      current = current,
      candidate = candidate,
      replacementName = shownName,
      onKeep = { pendingPermanent = null },
      onRewrite = {
        pendingPermanent = null
        onSelect(candidate)
        onDismiss()
      },
    )
  }
}

@Composable
private fun PermanentWarningLine() {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Row(
    Modifier.padding(bottom = spacing.s6),
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(spacing.s6),
  ) {
    Icon(
      painterResource(Res.drawable.ic_warning),
      contentDescription = null,
      modifier = Modifier.padding(top = 2.dp).size(WarningInlineIconSize),
      tint = colors.textMuted,
    )
    Text(
      boldThenPlain(
        stringResource(Res.string.regex_timing_permanent_warning_lead),
        stringResource(Res.string.regex_timing_permanent_warning_body),
      ),
      style = GlorianaTheme.type.material.bodySmall,
      color = colors.textMuted,
    )
  }
}

@Composable
private fun TimingOptionRow(timing: RegexTiming, selected: Boolean, onClick: () -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  ChoiceRow(selected, Role.RadioButton, onClick, Modifier.fillMaxWidth()) { source ->
    Row(
      Modifier.fillMaxWidth().padding(vertical = spacing.s8),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
      GlorianaRadioButton(selected = selected, onClick = null, interactionSource = source)
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
        Text(stringResource(timing.label), style = type.titleMedium, color = colors.text)
        Text(stringResource(timing.pickerLine), style = type.bodyMedium, color = colors.textMuted)
      }
    }
  }
}

@Composable
internal fun PermanentTimingConfirmDialog(
  current: RegexTiming,
  candidate: RegexTiming,
  replacementName: String,
  onKeep: () -> Unit,
  onRewrite: () -> Unit,
) {
  val keepFocus = remember { FocusRequester() }
  val choiceLabel = stringResource(candidate.label)
  val currentLabel = stringResource(current.label)
  val body = when (candidate) {
    RegexTiming.ReceiveAndEdit ->
      stringResource(Res.string.regex_timing_confirm_receive_edit, choiceLabel, replacementName)
    else ->
      stringResource(Res.string.regex_timing_confirm_receive, choiceLabel, replacementName)
  }
  GlorianaSheet(onKeep) {
    SheetTitle(stringResource(Res.string.regex_timing_confirm_title))
    Text(
      body,
      Modifier.padding(bottom = GlorianaTheme.spacing.s16),
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
    )
    val keep = @Composable { modifier: Modifier ->
      GlorianaButton(
        stringResource(Res.string.regex_timing_confirm_keep, currentLabel),
        onKeep,
        modifier.focusRequester(keepFocus),
        kind = ButtonKind.Ghost,
      )
    }
    val rewrite = @Composable { modifier: Modifier ->
      GlorianaButton(
        stringResource(Res.string.regex_timing_confirm_rewrite),
        onRewrite,
        modifier,
        kind = ButtonKind.Danger,
      )
    }
    SheetButtons(listOf(rewrite, keep), listOf(keep, rewrite))
    FocusFirstForKeyboard(keepFocus)
  }
}
