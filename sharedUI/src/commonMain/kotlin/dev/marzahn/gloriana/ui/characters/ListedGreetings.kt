package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.characters.fields.LongTextField
import dev.marzahn.gloriana.ui.components.AddButton
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.FieldMetrics
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.onceLaidOut
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.add_alternate_greeting
import dev.marzahn.gloriana.ui.resources.add_group_greeting
import dev.marzahn.gloriana.ui.resources.field_alternate_greeting
import dev.marzahn.gloriana.ui.resources.field_group_greeting
import dev.marzahn.gloriana.ui.resources.greeting_next
import dev.marzahn.gloriana.ui.resources.greeting_previous
import dev.marzahn.gloriana.ui.resources.greeting_removed
import dev.marzahn.gloriana.ui.resources.greetings_alternate_none
import dev.marzahn.gloriana.ui.resources.greetings_alternate_position
import dev.marzahn.gloriana.ui.resources.greetings_group_label
import dev.marzahn.gloriana.ui.resources.greetings_group_none
import dev.marzahn.gloriana.ui.resources.greetings_group_position
import dev.marzahn.gloriana.ui.resources.greetings_move_alternate_earlier
import dev.marzahn.gloriana.ui.resources.greetings_move_alternate_later
import dev.marzahn.gloriana.ui.resources.greetings_move_group_earlier
import dev.marzahn.gloriana.ui.resources.greetings_move_group_later
import dev.marzahn.gloriana.ui.resources.ic_arrow_downward
import dev.marzahn.gloriana.ui.resources.ic_arrow_upward
import dev.marzahn.gloriana.ui.resources.ic_chevron_left
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.ic_expand_more
import dev.marzahn.gloriana.ui.resources.remove_alternate_greeting
import dev.marzahn.gloriana.ui.resources.remove_group_greeting
import dev.marzahn.gloriana.ui.resources.reorder_moved
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val ExpandIconSize = 24.dp

internal enum class Aim { Picker, Previous, Next, Earlier, Later, Field, AddFirst }

internal data class Aimed(val list: GreetingList, val aim: Aim, val key: Int? = null)

internal class BoxActions(
  val enabled: Boolean,
  val onEdit: (CharacterEdit) -> Unit,
  val onAdd: (GreetingList) -> Int?,
  val onSay: (String) -> Unit,
  val onPick: (GreetingList) -> Unit,
)

internal class GreetingButtonWords(val earlier: StringResource, val later: StringResource, val remove: StringResource)

internal class GreetingWords(
  val name: StringResource,
  val position: StringResource,
  val buttons: GreetingButtonWords,
  val addSpoken: StringResource,
  val none: StringResource,
) {
  companion object {
    fun of(list: GreetingList) = when (list) {
      GreetingList.Alternate -> GreetingWords(
        Res.string.field_alternate_greeting,
        Res.string.greetings_alternate_position,
        GreetingButtonWords(
          Res.string.greetings_move_alternate_earlier,
          Res.string.greetings_move_alternate_later,
          Res.string.remove_alternate_greeting,
        ),
        Res.string.add_alternate_greeting,
        Res.string.greetings_alternate_none,
      )
      GreetingList.Group -> GreetingWords(
        Res.string.field_group_greeting,
        Res.string.greetings_group_position,
        GreetingButtonWords(
          Res.string.greetings_move_group_earlier,
          Res.string.greetings_move_group_later,
          Res.string.remove_group_greeting,
        ),
        Res.string.add_group_greeting,
        Res.string.greetings_group_none,
      )
    }
  }
}

internal class ShownList(
  copy: CharacterCopy,
  val list: GreetingList,
  val key: Int?,
  val shown: ShownGreetings,
) {
  val keys: List<Int> = copy.greetings(list).map(Greeting::key)
  val index: Int = keys.indexOf(key)
  val text: String = copy.greetings(list).getOrNull(index)?.text.orEmpty()
  val number: Int get() = index + 1
  val words = GreetingWords.of(list)

  fun show(at: Int) = shown.show(list, keys[at])

  fun aim(aim: Aim, key: Int? = null) {
    shown.aimed = Aimed(list, aim, key)
  }
}

@Composable
private fun Modifier.focusWhenAimedAt(shownList: ShownList, aim: Aim, key: Int? = null): Modifier {
  val shown = shownList.shown
  val target = Aimed(shownList.list, aim, key)
  val requester = remember { FocusRequester() }
  val wanted = shown.aimed == target
  return focusRequester(requester).onceLaidOut(target, wanted) {
    if (wanted) {
      requester.requestFocus()
      shown.aimed = null
    }
  }
}

@Composable
internal fun ListedGreetings(shownList: ShownList, actions: BoxActions) {
  val spacing = GlorianaTheme.spacing
  val key = shownList.key
  Column(Modifier.padding(top = spacing.s10)) {
    if (key == null) {
      NoGreetings(shownList, actions)
    } else {
      NavigationRow(shownList, actions)
      Spacer(Modifier.height(spacing.s8))
      key(shownList.list, key) { ShownField(shownList, key, actions) }
      Spacer(Modifier.height(spacing.s8))
      EditRow(shownList, key, actions)
    }
  }
}

@Composable
private fun NoGreetings(shownList: ShownList, actions: BoxActions) {
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12)) {
    Text(
      stringResource(shownList.words.none),
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
    )
    AddRow(
      stringResource(shownList.words.addSpoken),
      onClick = { actions.added(shownList) },
      modifier = Modifier.focusWhenAimedAt(shownList, Aim.AddFirst),
      density = ListDensity.Pane,
      enabled = actions.enabled,
    )
  }
}

@Composable
private fun NavigationRow(shownList: ShownList, actions: BoxActions) {
  val last = shownList.keys.lastIndex
  val index = shownList.index
  Row(verticalAlignment = Alignment.CenterVertically) {
    GreetingDropdown(
      stringResource(shownList.words.position, shownList.number, shownList.keys.size),
      { actions.onPick(shownList.list) },
      Modifier.weight(1f).focusWhenAimedAt(shownList, Aim.Picker),
    )
    GlorianaIconButton(
      Res.drawable.ic_chevron_left,
      stringResource(Res.string.greeting_previous),
      onClick = {
        shownList.show(index - 1)
        if (index - 1 == 0) shownList.aim(Aim.Next)
      },
      modifier = Modifier.focusWhenAimedAt(shownList, Aim.Previous),
      enabled = index > 0,
    )
    GlorianaIconButton(
      Res.drawable.ic_chevron_right,
      stringResource(Res.string.greeting_next),
      onClick = {
        shownList.show(index + 1)
        if (index + 1 == last) shownList.aim(Aim.Previous)
      },
      modifier = Modifier.focusWhenAimedAt(shownList, Aim.Next),
      enabled = index < last,
    )
  }
}

@Composable
private fun GreetingDropdown(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  Row(
    modifier
      .tappable(shape, role = Role.DropdownList, onClick = onClick)
      .border(1.dp, colors.borderStrong, shape)
      .defaultMinSize(minHeight = FieldMetrics.of(GlorianaTheme.widthClass).minHeight)
      .padding(horizontal = GlorianaTheme.spacing.s12),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Text(
      text,
      Modifier.weight(1f),
      style = GlorianaTheme.type.material.bodyLarge,
      color = colors.text,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Icon(painterResource(Res.drawable.ic_expand_more), null, Modifier.size(ExpandIconSize), tint = colors.textMuted)
  }
}

@Composable
private fun ShownField(shownList: ShownList, key: Int, actions: BoxActions) {
  val name = stringResource(shownList.words.name, shownList.number)
  val field = @Composable {
    LongTextField(
      name,
      shownList.text,
      { actions.onEdit(CharacterEdit.SetGreeting(shownList.list, key, it)) },
      Modifier.focusWhenAimedAt(shownList, Aim.Field, key),
      enabled = actions.enabled,
    )
  }
  when (shownList.list) {
    GreetingList.Alternate -> LabelledField(name, optional = true, field = field)
    GreetingList.Group -> {
      val label = stringResource(Res.string.greetings_group_label, shownList.number)
      LabelledField(label, field = field)
    }
  }
}

@Composable
private fun EditRow(shownList: ShownList, key: Int, actions: BoxActions) {
  val words = shownList.words
  val index = shownList.index
  val last = shownList.keys.lastIndex
  val number = shownList.number
  val size = shownList.keys.size
  val name = stringResource(words.name, number)
  val movedEarlier = stringResource(Res.string.reorder_moved, name, number - 1, size)
  val movedLater = stringResource(Res.string.reorder_moved, name, number + 1, size)
  val removedNews = stringResource(Res.string.greeting_removed, name)
  Row(verticalAlignment = Alignment.CenterVertically) {
    GlorianaIconButton(
      Res.drawable.ic_arrow_upward,
      stringResource(words.buttons.earlier, number),
      onClick = {
        actions.moved(shownList, key, index - 1, movedEarlier, Aim.Later.takeIf { index - 1 == 0 })
      },
      modifier = Modifier.focusWhenAimedAt(shownList, Aim.Earlier),
      enabled = actions.enabled && index > 0,
    )
    GlorianaIconButton(
      Res.drawable.ic_arrow_downward,
      stringResource(words.buttons.later, number),
      onClick = {
        actions.moved(shownList, key, index + 1, movedLater, Aim.Earlier.takeIf { index + 1 == last })
      },
      modifier = Modifier.focusWhenAimedAt(shownList, Aim.Later),
      enabled = actions.enabled && index < last,
    )
    GlorianaIconButton(
      Res.drawable.ic_close,
      stringResource(words.buttons.remove, number),
      onClick = { actions.removed(shownList, key, removedNews) },
      enabled = actions.enabled,
    )
    Spacer(Modifier.weight(1f))
    AddButton(
      stringResource(Res.string.add),
      stringResource(words.addSpoken),
      onClick = { actions.added(shownList) },
      enabled = actions.enabled,
    )
  }
}

private fun BoxActions.added(shownList: ShownList) {
  val key = onAdd(shownList.list) ?: return
  shownList.shown.showOnceAdded(shownList.list, key)
  shownList.aim(Aim.Field, key)
}

private fun BoxActions.moved(shownList: ShownList, key: Int, to: Int, news: String, aim: Aim?) {
  onEdit(CharacterEdit.MoveGreeting(shownList.list, key, to))
  onSay(news)
  aim?.let { shownList.aim(it) }
}

private fun BoxActions.removed(shownList: ShownList, key: Int, news: String) {
  val keys = shownList.keys
  val index = shownList.index
  shownList.shown.show(shownList.list, keys.getOrNull(index + 1) ?: keys.getOrNull(index - 1))
  onEdit(CharacterEdit.RemoveGreeting(shownList.list, key))
  onSay(news)
  shownList.aim(if (keys.size > 1) Aim.Picker else Aim.AddFirst)
}
