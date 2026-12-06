package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.CustomAccessibilityAction
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.resources.ic_call_split_20
import dev.marzahn.gloriana.ui.resources.ic_check_circle_20
import dev.marzahn.gloriana.ui.resources.ic_content_copy_20
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.resources.ic_keyboard_return_20
import dev.marzahn.gloriana.ui.resources.ic_text_select_end_20
import dev.marzahn.gloriana.ui.resources.ic_visibility
import dev.marzahn.gloriana.ui.resources.ic_visibility_off
import dev.marzahn.gloriana.ui.resources.message_continue
import dev.marzahn.gloriana.ui.resources.message_copy
import dev.marzahn.gloriana.ui.resources.message_fork
import dev.marzahn.gloriana.ui.resources.message_forking
import dev.marzahn.gloriana.ui.resources.message_hide
import dev.marzahn.gloriana.ui.resources.message_not_while_reply
import dev.marzahn.gloriana.ui.resources.message_not_while_written
import dev.marzahn.gloriana.ui.resources.message_recall
import dev.marzahn.gloriana.ui.resources.message_select
import dev.marzahn.gloriana.ui.resources.message_unhide
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun messageMenu(message: ShownMessage, context: BubbleContext): List<MenuItem> {
  val on = context.actions.on
  val id = message.id
  val notWhileWritten = stringResource(Res.string.message_not_while_written)
  val copyBlocked = notWhileWritten.takeUnless { message.copyable }
  val changeBlocked = notWhileWritten.takeIf { message.beingWritten }
  val continueBlocked = stringResource(Res.string.message_not_while_reply).takeIf { context.page.generating }
  val continues = id == context.page.continuable
  return listOfNotNull(
    menuItem(Res.string.message_copy, Res.drawable.ic_content_copy_20, copyBlocked) { context.copy(message) },
    menuItem(Res.string.edit, Res.drawable.ic_edit, changeBlocked) { on(MessageIntent.StartEdit(id)) },
    if (continues) {
      menuItem(Res.string.message_continue, Res.drawable.ic_text_select_end_20, continueBlocked) {
        on(MessageIntent.Continue(id))
      }
    } else {
      null
    },
    if (message.hidden) {
      menuItem(Res.string.message_unhide, Res.drawable.ic_visibility, changeBlocked) {
        on(MessageIntent.SetHidden(id, false))
      }
    } else {
      menuItem(Res.string.message_hide, Res.drawable.ic_visibility_off, changeBlocked) {
        on(MessageIntent.SetHidden(id, true))
      }
    },
    menuItem(Res.string.message_select, Res.drawable.ic_check_circle_20) { on(MessageIntent.Select(id)) },
    if (context.page.canGoOn) {
      if (context.work.forking) {
        MenuItem(stringResource(Res.string.message_forking), Res.drawable.ic_call_split_20, {}, enabled = false)
      } else {
        menuItem(Res.string.message_fork, Res.drawable.ic_call_split_20) { on(MessageIntent.Fork(id)) }
      }
    } else {
      null
    },
    menuItem(Res.string.message_recall, Res.drawable.ic_keyboard_return_20) { on(MessageIntent.Recall(id)) },
    menuItem(Res.string.delete, Res.drawable.ic_delete) { on(MessageIntent.AskToDelete(id)) },
  )
}

@Composable
private fun menuItem(
  label: StringResource,
  icon: DrawableResource,
  cannotRunBecause: String? = null,
  onClick: () -> Unit,
) = MenuItem(stringResource(label), icon, onClick, enabled = cannotRunBecause == null, detail = cannotRunBecause)

internal fun List<MenuItem>.asCustomActions(): List<CustomAccessibilityAction> =
  filter { it.enabled }.map { item ->
    CustomAccessibilityAction(item.label) {
      item.onClick()
      true
    }
  }
