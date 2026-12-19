package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.lorebook.DepthRole
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.ui.characters.fields.LongTextField
import dev.marzahn.gloriana.ui.components.GlorianaDropdownField
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.components.SideBySideWhereBothFit
import dev.marzahn.gloriana.ui.lorebooks.label
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_key
import dev.marzahn.gloriana.ui.resources.ic_notes
import dev.marzahn.gloriana.ui.resources.ic_place_item
import dev.marzahn.gloriana.ui.resources.lorebook_entry_add_key
import dev.marzahn.gloriana.ui.resources.lorebook_entry_always_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_content
import dev.marzahn.gloriana.ui.resources.lorebook_entry_content_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_depth
import dev.marzahn.gloriana.ui.resources.lorebook_entry_depth_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_kept_for_export
import dev.marzahn.gloriana.ui.resources.lorebook_entry_keys
import dev.marzahn.gloriana.ui.resources.lorebook_entry_keys_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_name
import dev.marzahn.gloriana.ui.resources.lorebook_entry_name_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_on
import dev.marzahn.gloriana.ui.resources.lorebook_entry_on_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_order
import dev.marzahn.gloriana.ui.resources.lorebook_entry_order_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_outlet_name
import dev.marzahn.gloriana.ui.resources.lorebook_entry_position
import dev.marzahn.gloriana.ui.resources.lorebook_entry_role
import dev.marzahn.gloriana.ui.resources.lorebook_entry_sent
import dev.marzahn.gloriana.ui.resources.lorebook_entry_sent_always
import dev.marzahn.gloriana.ui.resources.lorebook_entry_sent_on_key
import dev.marzahn.gloriana.ui.resources.lorebook_entry_text
import dev.marzahn.gloriana.ui.resources.lorebook_entry_when_sent
import dev.marzahn.gloriana.ui.resources.lorebook_entry_where
import dev.marzahn.gloriana.ui.resources.role_assistant
import dev.marzahn.gloriana.ui.resources.role_system
import dev.marzahn.gloriana.ui.resources.role_user
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private val DepthHintReadableWidth = 128.dp

private val notSentInGloriana =
  setOf(EntryPosition.AuthorsNoteTop, EntryPosition.AuthorsNoteBottom, EntryPosition.Outlet)

@Composable
internal fun WhenSentPanel(input: EntryInput, modifier: Modifier = Modifier) {
  val fields = input.fields
  Panel(
    Res.drawable.ic_key,
    stringResource(Res.string.lorebook_entry_when_sent),
    listOf(
      {
        SwitchRow(
          stringResource(Res.string.lorebook_entry_on),
          stringResource(Res.string.lorebook_entry_on_hint),
          !fields.disabled,
        ) { on -> input.edit { copy(disabled = !on) } }
      },
      {
        val segments = listOf(
          Segment(false, stringResource(Res.string.lorebook_entry_sent_on_key)),
          Segment(true, stringResource(Res.string.lorebook_entry_sent_always)),
        )
        val hint = if (fields.constant) AnnotatedString(stringResource(Res.string.lorebook_entry_always_hint)) else null
        LabelledField(stringResource(Res.string.lorebook_entry_sent), hint = hint) {
          SegmentedControl(
            segments,
            fields.constant,
            { always -> input.edit { copy(constant = always) } },
            width = SegmentWidth.Filling,
          )
        }
      },
      {
        ChipField(
          ChipFieldText(
            stringResource(Res.string.lorebook_entry_keys),
            stringResource(Res.string.lorebook_entry_add_key),
            stringResource(Res.string.lorebook_entry_keys_hint),
          ),
          fields.keys,
          { keys -> input.edit { copy(keys = keys) } },
        )
      },
    ),
    modifier,
  )
}

@Composable
internal fun TextPanel(input: EntryInput, modifier: Modifier = Modifier) {
  val fields = input.fields
  Panel(
    Res.drawable.ic_notes,
    stringResource(Res.string.lorebook_entry_text),
    listOf(
      {
        LabelledField(
          stringResource(Res.string.lorebook_entry_name),
          hint = AnnotatedString(stringResource(Res.string.lorebook_entry_name_hint)),
          optional = true,
        ) {
          GlorianaTextField(fields.comment, { name -> input.edit { copy(comment = name) } }, Modifier.fillMaxWidth())
        }
      },
      {
        val label = stringResource(Res.string.lorebook_entry_content)
        LabelledField(label, hint = AnnotatedString(stringResource(Res.string.lorebook_entry_content_hint))) {
          LongTextField(label, fields.content, { content -> input.edit { copy(content = content) } })
        }
      },
    ),
    modifier,
  )
}

@Composable
internal fun WhereItGoesPanel(input: EntryInput, modifier: Modifier = Modifier) {
  val fields = input.fields
  val numbers = input.numbers
  Panel(
    Res.drawable.ic_place_item,
    stringResource(Res.string.lorebook_entry_where),
    listOf(
      {
        Column(
          Modifier.animateContentSize(GlorianaTheme.motion.spatial.default.spec()),
          verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s16),
        ) {
          PositionField(input)
          when (fields.position) {
            EntryPosition.AtDepth -> DepthAndRole(input)
            EntryPosition.Outlet -> LabelledField(stringResource(Res.string.lorebook_entry_outlet_name)) {
              GlorianaTextField(
                fields.outletName,
                { name -> input.edit { copy(outletName = name) } },
                Modifier.fillMaxWidth(),
              )
            }
            else -> Unit
          }
        }
      },
      {
        NumberField(
          NumberFieldText(
            stringResource(Res.string.lorebook_entry_order),
            stringResource(Res.string.lorebook_entry_order_hint),
          ),
          numbers.order,
          input,
        )
      },
    ),
    modifier,
  )
}

@Composable
private fun PositionField(input: EntryInput) {
  val position = input.fields.position
  val keptLine = if (position in notSentInGloriana) {
    AnnotatedString(stringResource(Res.string.lorebook_entry_kept_for_export))
  } else {
    null
  }
  LabelledField(stringResource(Res.string.lorebook_entry_position), hint = keptLine) {
    GlorianaDropdownField(
      selected = position,
      options = EntryPosition.entries,
      label = { stringResource(it.label) },
      onSelect = { position -> input.edit { copy(position = position) } },
      placeholder = "",
    )
  }
}

@Composable
private fun DepthAndRole(input: EntryInput) {
  val roles = listOf(
    Segment(DepthRole.System, stringResource(Res.string.role_system)),
    Segment(DepthRole.User, stringResource(Res.string.role_user)),
    Segment(DepthRole.Assistant, stringResource(Res.string.role_assistant)),
  )
  SideBySideWhereBothFit(
    firstReadableWidth = DepthHintReadableWidth,
    first = {
      NumberField(
        NumberFieldText(
          stringResource(Res.string.lorebook_entry_depth),
          stringResource(Res.string.lorebook_entry_depth_hint),
        ),
        input.numbers.depth,
        input,
      )
    },
    second = {
      LabelledField(stringResource(Res.string.lorebook_entry_role)) {
        SegmentedControl(roles, input.fields.role, { role -> input.edit { copy(role = role) } })
      }
    },
  )
}
