package dev.marzahn.gloriana.ui.characters

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.text.style.TextOverflow
import dev.marzahn.gloriana.ui.characters.fields.LongTextField
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.HostingLabelEnd
import dev.marzahn.gloriana.ui.components.LabelEnd
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.lists.ColumnRowPlaces
import dev.marzahn.gloriana.ui.lists.ReorderAnnouncement
import dev.marzahn.gloriana.ui.lists.ReorderHandle
import dev.marzahn.gloriana.ui.lists.ReorderNews
import dev.marzahn.gloriana.ui.lists.RowLift
import dev.marzahn.gloriana.ui.lists.RowMoves
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.ScrollWhileDragging
import dev.marzahn.gloriana.ui.lists.Step
import dev.marzahn.gloriana.ui.lists.fingerPlacement
import dev.marzahn.gloriana.ui.lists.followsFinger
import dev.marzahn.gloriana.ui.lists.liftedLook
import dev.marzahn.gloriana.ui.lists.movedText
import dev.marzahn.gloriana.ui.lists.shown
import dev.marzahn.gloriana.ui.lists.stepped
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add_alternate_greeting
import dev.marzahn.gloriana.ui.resources.add_group_greeting
import dev.marzahn.gloriana.ui.resources.field_alternate_greeting
import dev.marzahn.gloriana.ui.resources.field_alternate_greetings
import dev.marzahn.gloriana.ui.resources.field_group_greeting
import dev.marzahn.gloriana.ui.resources.field_group_greetings
import dev.marzahn.gloriana.ui.resources.greeting_removed
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.remove_alternate_greeting
import dev.marzahn.gloriana.ui.resources.remove_group_greeting
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val LIFTED_LINES = 2

private sealed interface Said {
  class Moved(val name: String, val key: Int) : Said

  class Removed(val name: String) : Said
}

private class SaidNews(val said: Said, val serial: Int)

private sealed interface FocusAim {
  data class Handle(val key: Int) : FocusAim

  data class Field(val key: Int) : FocusAim

  data object Add : FocusAim
}

private class FocusTargets {
  private val handles = mutableMapOf<Int, FocusRequester>()
  private val fields = mutableMapOf<Int, FocusRequester>()
  val add = FocusRequester()

  fun handle(key: Int): FocusRequester = handles.getOrPut(key) { FocusRequester() }

  fun field(key: Int): FocusRequester = fields.getOrPut(key) { FocusRequester() }

  fun of(aim: FocusAim): FocusRequester = when (aim) {
    is FocusAim.Handle -> handle(aim.key)
    is FocusAim.Field -> field(aim.key)
    FocusAim.Add -> add
  }
}

private class GreetingLabels(val names: List<String>, val removes: List<String>)

private class GreetingMoves(
  val list: GreetingList,
  override val arranged: List<Int>,
  override val lift: RowLift<Int>,
  override val enabled: Boolean,
  val labels: GreetingLabels,
  private val settle: AnimationSpec<Float>,
  val onEdit: (CharacterEdit) -> Unit,
  private val onSaid: (Said) -> Unit,
  private val onAim: (FocusAim) -> Unit,
) : RowMoves<Int> {
  override fun name(key: Int): String = labels.names.getOrElse(arranged.indexOf(key)) { "" }

  override fun move(key: Int, step: Step) {
    arranged.stepped(key, step)?.let { moved(key, it) }
  }

  override fun drop() {
    lift.drop(settle)?.let { moved(it.key, it.order) }
  }

  fun remove(key: Int) {
    val next = arranged.getOrNull(arranged.indexOf(key) + 1)
    onEdit(CharacterEdit.RemoveGreeting(list, key))
    onSaid(Said.Removed(name(key)))
    onAim(next?.let(FocusAim::Handle) ?: FocusAim.Add)
  }

  private fun moved(key: Int, order: List<Int>) {
    onEdit(CharacterEdit.MoveGreeting(list, key, order.indexOf(key)))
    onSaid(Said.Moved(name(key), key))
  }
}

@Composable
internal fun GreetingsField(
  list: GreetingList,
  greetings: List<Greeting>,
  enabled: Boolean,
  viewport: ScrollViewport,
  onEdit: (CharacterEdit) -> Unit,
  onAdd: () -> Int?,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()
  val places = remember(viewport) { ColumnRowPlaces<Int>(viewport) }
  val lift = remember(places, scope) { RowLift(places, scope) }
  val focus = remember { FocusTargets() }
  var said by remember { mutableStateOf<SaidNews?>(null) }
  var aim by remember { mutableStateOf<FocusAim?>(null) }
  val arranged = greetings.map(Greeting::key)
  LaunchedEffect(lift, arranged) {
    lift.arrangedChanged()
    places.keep(arranged)
  }
  ScrollWhileDragging(lift)
  LaunchedEffect(aim, arranged) {
    aim?.let { focus.of(it).requestFocus() }
    aim = null
  }
  val moves = GreetingMoves(
    list = list,
    arranged = arranged,
    lift = lift,
    enabled = enabled,
    labels = greetingLabels(list, arranged.size),
    settle = GlorianaTheme.motion.standard.tween(),
    onEdit = onEdit,
    onSaid = { said = SaidNews(it, (said?.serial ?: 0) + 1) },
    onAim = { aim = it },
  )
  val texts = greetings.associate { it.key to it.text }
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    ListTitle(list)
    LookaheadScope {
      Column {
        moves.shown.forEachIndexed { index, greetingKey ->
          key(greetingKey) {
            GreetingBlock(moves, places, focus, GreetingAt(greetingKey, index, texts[greetingKey].orEmpty()))
          }
        }
      }
    }
    AddRow(
      stringResource(addLabel(list)),
      onClick = { onAdd()?.let { aim = FocusAim.Field(it) } },
      modifier = Modifier.focusRequester(focus.add),
      density = ListDensity.Pane,
      enabled = enabled,
    )
    ReorderAnnouncement(moves, said?.let { ReorderNews(saidText(moves, it.said), it.serial) })
  }
}

@Composable
private fun ListTitle(list: GreetingList) {
  Text(
    stringResource(Res.string.field_optional, stringResource(listTitle(list))),
    style = GlorianaTheme.type.material.labelMedium,
    color = GlorianaTheme.colors.textSubtle,
  )
}

private class GreetingAt(val key: Int, val index: Int, val text: String)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LookaheadScope.GreetingBlock(
  moves: GreetingMoves,
  places: ColumnRowPlaces<Int>,
  focus: FocusTargets,
  greeting: GreetingAt,
) {
  val key = greeting.key
  val lift = moves.lift
  val motion = GlorianaTheme.motion
  val spacing = GlorianaTheme.spacing
  val label = moves.labels.names.getOrElse(greeting.index) { "" }
  val placement = if (lift.followsFinger(key)) {
    lift.fingerPlacement(key)
  } else {
    Modifier.animateBounds(
      this,
      boundsTransform = { _, _ -> tween(motion.emphasized.durationMillis, easing = motion.emphasized.easing) },
    )
  }
  val labelEnd = remember { LabelEnd() }
  Column(
    places.row(key).then(placement).padding(bottom = spacing.s12).then(liftedLook(lift, key)),
    verticalArrangement = Arrangement.spacedBy(spacing.s6),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      ReorderHandle(moves, key, Modifier.focusRequester(focus.handle(key)))
      Text(
        label,
        Modifier.weight(1f),
        style = GlorianaTheme.type.material.labelMedium,
        color = GlorianaTheme.colors.textSubtle,
      )
      labelEnd.Shown()
      GlorianaIconButton(
        Res.drawable.ic_close,
        moves.labels.removes.getOrElse(greeting.index) { "" },
        onClick = { moves.remove(key) },
        enabled = moves.enabled,
      )
    }
    if (lift.lifted == key) {
      LiftedText(greeting.text)
    } else {
      HostingLabelEnd(labelEnd) {
        LongTextField(
          label,
          greeting.text,
          { moves.onEdit(CharacterEdit.SetGreeting(moves.list, key, it)) },
          enabled = moves.enabled,
          focus = focus.field(key),
        )
      }
    }
  }
}

@Composable
private fun LiftedText(text: String) {
  Text(
    text,
    Modifier.fillMaxWidth().padding(horizontal = GlorianaTheme.spacing.s12),
    style = GlorianaTheme.type.reading,
    color = GlorianaTheme.colors.text,
    maxLines = LIFTED_LINES,
    overflow = TextOverflow.Ellipsis,
  )
}

@Composable
private fun saidText(moves: GreetingMoves, said: Said): String = when (said) {
  is Said.Moved -> movedText(moves, said.name, said.key)
  is Said.Removed -> stringResource(Res.string.greeting_removed, said.name)
}

@Composable
private fun greetingLabels(list: GreetingList, count: Int): GreetingLabels {
  val (name, remove) = when (list) {
    GreetingList.Alternate -> Res.string.field_alternate_greeting to Res.string.remove_alternate_greeting
    GreetingList.Group -> Res.string.field_group_greeting to Res.string.remove_group_greeting
  }
  return GreetingLabels(numbered(name, count), numbered(remove, count))
}

@Composable
private fun numbered(label: StringResource, count: Int): List<String> = (1..count).map { stringResource(label, it) }

private fun listTitle(list: GreetingList) = when (list) {
  GreetingList.Alternate -> Res.string.field_alternate_greetings
  GreetingList.Group -> Res.string.field_group_greetings
}

private fun addLabel(list: GreetingList) = when (list) {
  GreetingList.Alternate -> Res.string.add_alternate_greeting
  GreetingList.Group -> Res.string.add_group_greeting
}
