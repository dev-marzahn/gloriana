package dev.marzahn.gloriana.ui.contextlog

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.contextlog.LoggedSection
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.Folding
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.PanelHeading
import dev.marzahn.gloriana.ui.components.RowDivider
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_description
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.ic_expand_more_20
import dev.marzahn.gloriana.ui.resources.ic_unfold_less
import dev.marzahn.gloriana.ui.resources.ic_unfold_more
import dev.marzahn.gloriana.ui.resources.log_collapsed
import dev.marzahn.gloriana.ui.resources.log_expanded
import dev.marzahn.gloriana.ui.resources.log_fold_all
import dev.marzahn.gloriana.ui.resources.log_origin_chat_history
import dev.marzahn.gloriana.ui.resources.log_prompt
import dev.marzahn.gloriana.ui.resources.log_prompt_order
import dev.marzahn.gloriana.ui.resources.log_row_spoken
import dev.marzahn.gloriana.ui.resources.log_row_spoken_with_ejs_error
import dev.marzahn.gloriana.ui.resources.log_unfold_all
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.withTabularFigures
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private const val FOLD_LINES = 8
private val ChevronSize = 20.dp
private val OriginIconSize = 14.dp
private val ErrorIconSize = 16.dp
private val FoldHeadHeight = 48.dp

@Composable
internal fun PromptPart(state: ContextLogPageState.Shown, onIntent: (ContextLogIntent) -> Unit) {
  val spacing = GlorianaTheme.spacing
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      PanelHeading(Res.drawable.ic_description, stringResource(Res.string.log_prompt), Modifier.weight(1f))
      GlorianaButton(
        stringResource(if (state.allFolded) Res.string.log_unfold_all else Res.string.log_fold_all),
        { onIntent(ContextLogIntent.FoldAll) },
        kind = ButtonKind.Ghost,
        icon = if (state.allFolded) Res.drawable.ic_unfold_more else Res.drawable.ic_unfold_less,
        size = ButtonSize.Small,
      )
    }
    Text(
      stringResource(Res.string.log_prompt_order),
      style = GlorianaTheme.type.material.bodySmall,
      color = GlorianaTheme.colors.textSubtle,
    )
    PanelFrame {
      state.page.rows.forEachIndexed { index, row ->
        if (index > 0) RowDivider()
        FoldRow(row, folded = index in state.folded, state.page.log.characterName) {
          onIntent(ContextLogIntent.Fold(index))
        }
      }
    }
  }
}

@Composable
private fun FoldRow(row: PromptRow, folded: Boolean, characterName: String, onToggle: () -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val name = when (row) {
    is PromptRow.Section -> rowName(row)
    is PromptRow.History -> stringResource(Res.string.log_origin_chat_history)
  }
  val origin = originLine(row)
  val ejsErrors = (row as? PromptRow.Section)?.ejsErrors.orEmpty().map { ejsErrorLine(it) }
  val head = stringResource(Res.string.log_row_spoken, name, origin.text, spokenTokens(row.count))
  val spoken = ejsErrors.fold(head) { said, error ->
    stringResource(Res.string.log_row_spoken_with_ejs_error, said, error)
  }
  val state = stringResource(if (folded) Res.string.log_collapsed else Res.string.log_expanded)
  Column(Modifier.fillMaxWidth()) {
    Row(
      Modifier
        .fillMaxWidth()
        .heightIn(min = FoldHeadHeight)
        .tappable(GlorianaTheme.shapes.control, onClick = onToggle)
        .clearAndSetSemantics {
          contentDescription = spoken
          stateDescription = state
          role = Role.Button
          onClick {
            onToggle()
            true
          }
        }
        .padding(horizontal = spacing.s16, vertical = spacing.s10),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s10),
    ) {
      Icon(
        painterResource(if (folded) Res.drawable.ic_chevron_right else Res.drawable.ic_expand_more_20),
        null,
        Modifier.size(ChevronSize),
        tint = colors.textSubtle,
      )
      Column(Modifier.weight(1f)) {
        Text(name, style = type.bodyLarge.copy(fontWeight = FontWeight.Medium), color = colors.text)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
          Icon(painterResource(origin.icon), null, Modifier.size(OriginIconSize), tint = colors.textSubtle)
          Text(origin.text, style = type.labelSmall, color = colors.textSubtle)
        }
        ejsErrors.forEach { EjsErrorLine(it) }
      }
      Count(row.count)
    }
    Unfolded(!folded) {
      Column(Modifier.padding(start = spacing.s16, end = spacing.s16, bottom = spacing.s14)) {
        when (row) {
          is PromptRow.Section -> SectionText(row.text)
          is PromptRow.History -> HistoryMessages(row.messages, characterName)
        }
      }
    }
  }
}

@Composable
private fun EjsErrorLine(text: String) {
  val colors = GlorianaTheme.colors
  Row(horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    Icon(painterResource(Res.drawable.ic_error), null, Modifier.size(ErrorIconSize), tint = colors.dangerText)
    Text(text, style = GlorianaTheme.type.material.labelSmall, color = colors.dangerText)
  }
}

@Composable
private fun Unfolded(shown: Boolean, content: @Composable () -> Unit) {
  val reduced = GlorianaTheme.reducedMotion
  val motion = GlorianaTheme.motion.standard
  AnimatedVisibility(
    shown,
    enter = if (reduced) EnterTransition.None else expandVertically(motion.tween()),
    exit = if (reduced) ExitTransition.None else shrinkVertically(motion.tween()),
  ) { content() }
}

@Composable
internal fun SectionText(text: String) {
  Folding(FOLD_LINES, GlorianaTheme.colors.raised) {
    Text(text, style = GlorianaTheme.type.reading, color = GlorianaTheme.colors.text)
  }
}

@Composable
private fun HistoryMessages(messages: List<LoggedSection>, characterName: String) {
  val spacing = GlorianaTheme.spacing
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s10)) {
    messages.forEachIndexed { index, message ->
      if (index > 0) RowDivider()
      Column(verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
        SpeakerLine(speaker(message, characterName), message.count)
        SectionText(message.text)
      }
    }
  }
}

@Composable
internal fun SpeakerLine(speaker: String, count: TokenCount) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(
      speaker,
      Modifier.weight(1f),
      style = GlorianaTheme.type.material.labelMedium,
      color = GlorianaTheme.colors.textSubtle,
    )
    Count(count)
  }
}

@Composable
internal fun Count(count: TokenCount) {
  Text(
    marked(count),
    style = GlorianaTheme.type.material.labelMedium.withTabularFigures(),
    color = GlorianaTheme.colors.textMuted,
  )
}
