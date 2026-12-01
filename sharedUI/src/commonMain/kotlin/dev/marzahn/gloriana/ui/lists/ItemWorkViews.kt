package dev.marzahn.gloriana.ui.lists

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.Confirmation
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.GlorianaConfirmation
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.NotDeletedNote
import dev.marzahn.gloriana.ui.components.NotMadeDefaultNote
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_title
import dev.marzahn.gloriana.ui.resources.deleting
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_star
import dev.marzahn.gloriana.ui.resources.make_default
import dev.marzahn.gloriana.ui.resources.more_for
import org.jetbrains.compose.resources.stringResource

@Composable
fun ItemWorkNotes(
  work: ItemWork,
  name: String,
  default: DefaultDeletion,
  onMakeDefault: () -> Unit,
  onAskToDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (work.notMadeDefault) NotMadeDefaultNote(name, onMakeDefault, modifier)
  ItemNotDeletedNote(work, name, default, onAskToDelete, modifier)
}

@Composable
fun ItemNotDeletedNote(
  work: ItemWork,
  name: String,
  default: DefaultDeletion,
  onAskToDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  work.notDeleted?.let { why -> NotDeletedNote(why, name, default, onAskToDelete, modifier) }
}

@Composable
fun ItemDeleteQuestion(
  work: ItemWork,
  name: String,
  lines: @Composable (DeleteImpact) -> List<String>,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val impact = work.askedImpact ?: return
  val deleting = work.activity is ItemActivity.Deleting
  GlorianaConfirmation(
    Confirmation(
      title = stringResource(Res.string.delete_title, name),
      lines = lines(impact),
      confirmLabel = stringResource(if (deleting) Res.string.deleting else Res.string.delete),
    ),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    busy = deleting,
  )
}

@Composable
fun DefaultAndDeleteMenu(
  name: String,
  isDefault: Boolean,
  deletion: DefaultDeletion,
  onMakeDefault: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  GlorianaMoreMenu(
    stringResource(Res.string.more_for, name),
    listOfNotNull(makeDefaultMenuItem(isDefault, onMakeDefault), deleteMenuItem(deletion, isDefault, onDelete)),
    modifier,
  )
}

@Composable
fun makeDefaultMenuItem(isDefault: Boolean, onClick: () -> Unit): MenuItem? =
  MenuItem(stringResource(Res.string.make_default), Res.drawable.ic_star, onClick).takeUnless { isDefault }

@Composable
fun deleteMenuItem(default: DefaultDeletion, isDefault: Boolean, onClick: () -> Unit): MenuItem {
  val label = stringResource(Res.string.delete)
  return if (isDefault && default is DefaultDeletion.Refused) {
    MenuItem(label, Res.drawable.ic_delete, onClick, enabled = false, detail = stringResource(default.menuDetail))
  } else {
    MenuItem(label, Res.drawable.ic_delete, onClick)
  }
}
