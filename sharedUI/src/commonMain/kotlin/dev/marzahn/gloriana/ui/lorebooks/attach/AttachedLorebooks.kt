package dev.marzahn.gloriana.ui.lorebooks.attach

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.EditPencil
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.attach_a_lorebook
import dev.marzahn.gloriana.ui.resources.attach_detach
import dev.marzahn.gloriana.ui.resources.attach_from_its_file
import dev.marzahn.gloriana.ui.resources.attach_lorebook_entries
import dev.marzahn.gloriana.ui.resources.attach_lorebooks_field
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

class AttachedLorebooks(
  val lorebooks: List<LorebookItem>,
  val attachedIds: Set<Uuid>,
  val subjectName: String,
  private val broughtByFile: Uuid? = null,
) {
  val attached: List<LorebookItem> get() = lorebooks.filter { it.id in attachedIds }

  val choices: AttachChoices get() = AttachChoices(lorebooks, attachedIds, subjectName)

  fun fromItsFile(lorebook: LorebookItem): Boolean = lorebook.id == broughtByFile
}

@Composable
internal fun LorebookAttachments(
  attachments: AttachedLorebooks,
  hint: String,
  enabled: Boolean,
  onEdit: (AttachEdit) -> Unit,
) {
  var picking by rememberSaveable { mutableStateOf(false) }
  LabelledField(
    stringResource(Res.string.attach_lorebooks_field),
    hint = AnnotatedString(hint),
    optional = true,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
      attachments.attached.forEach { lorebook ->
        LorebookRow(lorebook, attachments.fromItsFile(lorebook)) {
          DetachButton(lorebook.name, enabled) { onEdit(AttachEdit.Detach(lorebook.id)) }
        }
      }
      AddRow(stringResource(Res.string.attach_a_lorebook), { picking = true }, AddRowSize.S, enabled = enabled)
    }
  }
  if (picking) {
    AttachLorebookDialog(attachments.choices, { onEdit(AttachEdit.Attach(it)) }, onDismiss = { picking = false })
  }
}

@Composable
internal fun ChatLorebookRow(lorebook: LorebookItem, onEdit: () -> Unit, onDetach: (() -> Unit)?) {
  val spacing = GlorianaTheme.spacing
  val detachGap = if (GlorianaTheme.widthClass.pointerDense) spacing.s8 else 0.dp
  LorebookRow(lorebook, fromItsFile = false) {
    EditPencil(lorebook.name, onEdit)
    if (onDetach != null) {
      Spacer(Modifier.width(detachGap))
      DetachButton(lorebook.name, enabled = true, onDetach = onDetach)
    }
  }
}

@Composable
private fun LorebookRow(
  lorebook: LorebookItem,
  fromItsFile: Boolean,
  trailing: @Composable RowScope.() -> Unit,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val entries = entriesText(lorebook.entryCount)
  Row(verticalAlignment = Alignment.CenterVertically) {
    RowTile(Res.drawable.ic_menu_book, ListDensity.Screen)
    Spacer(Modifier.width(spacing.s12))
    Column(Modifier.weight(1f)) {
      Text(lorebook.name, style = type.bodyLarge, color = colors.text)
      Text(
        if (fromItsFile) stringResource(Res.string.attach_from_its_file, entries) else entries,
        style = type.bodyMedium,
        color = colors.textMuted,
      )
    }
    Spacer(Modifier.width(spacing.s12))
    trailing()
  }
}

@Composable
private fun DetachButton(lorebookName: String, enabled: Boolean, onDetach: () -> Unit) {
  GlorianaIconButton(
    Res.drawable.ic_close,
    stringResource(Res.string.attach_detach, lorebookName),
    onDetach,
    enabled = enabled,
  )
}

@Composable
internal fun entriesText(count: Int): String = pluralStringResource(Res.plurals.attach_lorebook_entries, count, count)
