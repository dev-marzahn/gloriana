package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_close_20
import dev.marzahn.gloriana.ui.resources.tags_field_add_new
import dev.marzahn.gloriana.ui.resources.tags_field_hint
import dev.marzahn.gloriana.ui.resources.tags_field_placeholder
import dev.marzahn.gloriana.ui.resources.tags_field_remove
import dev.marzahn.gloriana.ui.state.ListChange
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val TagChipPadTiny = 2.dp
private val TagChipPadSmall = 4.dp
private val TagChipRadius = 4.dp
private val TagChipMinHeight = 26.dp
private val TagChipRemoveIconSize = 16.dp
private val SuggestionIconSize = 18.dp

@Composable
fun TagsField(
  label: String,
  tags: List<String>,
  knownTags: KnownTags,
  onChange: (ListChange<String>) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  hint: String? = null,
) {
  val vocabulary = remember(knownTags) { TagVocabulary.Open(knownTags) }
  TagsField(
    label = label,
    tags = tags,
    vocabulary = vocabulary,
    onChange = onChange,
    modifier = modifier,
    enabled = enabled,
    hint = hint,
  )
}

@Composable
fun TagsField(
  label: String,
  tags: List<String>,
  vocabulary: TagVocabulary,
  onChange: (ListChange<String>) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  hint: String? = null,
) {
  val state = remember { TagsInputState() }
  val unknownMessage = (vocabulary as? TagVocabulary.LibraryOnly)
    ?.takeIf { tags.any { tag -> !vocabulary.isKnown(tag) } }
    ?.unknownTagMessage
  val shownHint = AnnotatedString(hint ?: stringResource(Res.string.tags_field_hint))
  LabelledField(label, modifier, hint = shownHint, optional = true, labelPlace = LabelPlace.Above) {
    Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
      if (tags.isNotEmpty()) {
        TagChipsRow(
          tags = tags,
          isSubtle = { tag -> !vocabulary.isKnown(tag) },
          selectedLast = state.selectedLast,
          enabled = enabled,
          onRemove = { tag ->
            state.selectedLast = false
            onChange { it - tag }
          },
        )
      }
      TagsInputBox(state, tags, enabled, vocabulary, onChange)
      if (unknownMessage != null) {
        Text(
          unknownMessage,
          style = GlorianaTheme.type.material.bodySmall,
          color = GlorianaTheme.colors.textSubtle,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagChipsRow(
  tags: List<String>,
  isSubtle: (String) -> Boolean,
  selectedLast: Boolean,
  enabled: Boolean,
  onRemove: (String) -> Unit,
) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
  ) {
    tags.forEachIndexed { index, tag ->
      TagChip(
        name = tag,
        highlighted = selectedLast && index == tags.lastIndex,
        subtle = isSubtle(tag),
        enabled = enabled,
        onRemove = { onRemove(tag) },
      )
    }
  }
}

@Composable
private fun TagsInputBox(
  state: TagsInputState,
  tags: List<String>,
  enabled: Boolean,
  vocabulary: TagVocabulary,
  onChange: (ListChange<String>) -> Unit,
) {
  val menu = remember(state.typing, tags, enabled, state.suggestionsDismissed, vocabulary) {
    tagMenuModel(state.typing, tags, enabled, state.suggestionsDismissed, vocabulary)
  }

  fun commit(raw: String) = state.commit(raw, vocabulary, onChange)

  fun pickOption(index: Int) {
    menu.optionAt(index)?.let(::commit)
  }

  fun onEnter() {
    val picked = if (menu.activeOptions > 0) menu.optionAt(state.highlightedIndex) else null
    if (picked != null) commit(picked) else if (state.typing.isNotBlank()) commit(state.typing)
  }

  Box(Modifier.fillMaxWidth()) {
    GlorianaTextField(
      value = state.typing,
      onValueChange = { next -> handleTypedTagValue(state, next, vocabulary, onChange) },
      modifier = Modifier
        .fillMaxWidth()
        .onFocusChanged { focus ->
          if (state.hadFocus && !focus.isFocused && state.typing.isNotBlank()) commit(state.typing)
          state.hadFocus = focus.isFocused
        }
        .onPreviewKeyEvent { event ->
          enabled && state.onKeyEvent(event, tags, menu.activeOptions, ::onEnter, onChange)
        },
      enabled = enabled,
      placeholder = stringResource(Res.string.tags_field_placeholder),
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = { if (state.typing.isNotBlank()) commit(state.typing) }),
      answer = PageAnswer.AtOnce,
    )
    TagSuggestionsMenu(
      expanded = menu.expanded,
      query = menu.query,
      suggestions = menu.suggestions,
      showAddNew = menu.showAddNew,
      highlightedIndex = state.highlightedIndex,
      onPick = ::pickOption,
      onDismiss = { state.suggestionsDismissed = true },
    )
  }
}

@Composable
private fun TagChip(name: String, highlighted: Boolean, subtle: Boolean, enabled: Boolean, onRemove: () -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = RoundedCornerShape(TagChipRadius)
  val background = if (highlighted) colors.accentSoft else colors.surface2
  val border = if (highlighted) colors.accent else colors.borderSubtle
  val baseColor = if (subtle) colors.textSubtle else colors.textMuted
  val textColor = (if (highlighted) colors.accentText else baseColor).disabledUnless(enabled)
  val removeDescription = stringResource(Res.string.tags_field_remove, name)
  Row(
    Modifier
      .heightIn(min = TagChipMinHeight)
      .clip(shape)
      .background(background, shape)
      .border(1.dp, border, shape)
      .padding(start = spacing.s8, end = TagChipPadSmall, top = TagChipPadTiny, bottom = TagChipPadTiny),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(TagChipPadSmall),
  ) {
    Text(name, style = GlorianaTheme.type.material.labelMedium, color = textColor)
    Box(
      Modifier
        .clip(shape)
        .clickable(
          enabled = enabled,
          role = Role.Button,
          indication = GlorianaIndication(shape),
          interactionSource = null,
          onClick = onRemove,
        )
        .semantics { contentDescription = removeDescription }
        .padding(TagChipPadTiny),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        painterResource(Res.drawable.ic_close_20),
        contentDescription = null,
        modifier = Modifier.size(TagChipRemoveIconSize),
        tint = textColor,
      )
    }
  }
}

@Composable
private fun TagSuggestionsMenu(
  expanded: Boolean,
  query: String,
  suggestions: List<TagWithCount>,
  showAddNew: Boolean,
  highlightedIndex: Int,
  onPick: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  GlorianaMenu(
    expanded = expanded,
    onDismiss = onDismiss,
    properties = PopupProperties(focusable = false),
  ) {
    suggestions.forEachIndexed { index, item ->
      DropdownMenuItem(
        text = {
          Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              highlightedMatch(item.tag.name, query, colors.accentText),
              style = type.bodyLarge,
              color = colors.text,
            )
            Text(
              item.count.toString(),
              style = type.bodySmall,
              color = colors.textSubtle,
              modifier = Modifier.padding(start = GlorianaTheme.spacing.s12),
            )
          }
        },
        onClick = { onPick(index) },
        modifier = if (index == highlightedIndex) Modifier.background(colors.accentSoft) else Modifier,
      )
    }
    if (showAddNew) {
      val addIndex = suggestions.size
      DropdownMenuItem(
        text = {
          Text(
            stringResource(Res.string.tags_field_add_new, query),
            style = type.bodyLarge,
            color = colors.accentText,
          )
        },
        leadingIcon = {
          Icon(
            painterResource(Res.drawable.ic_add_20),
            null,
            Modifier.size(SuggestionIconSize),
            tint = colors.accentText,
          )
        },
        onClick = { onPick(addIndex) },
        modifier = if (addIndex == highlightedIndex) Modifier.background(colors.accentSoft) else Modifier,
      )
    }
  }
}
