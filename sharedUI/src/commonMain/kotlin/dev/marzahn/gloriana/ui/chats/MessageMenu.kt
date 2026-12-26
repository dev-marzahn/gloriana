package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.CustomAccessibilityAction
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.ui.components.MenuGroup
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.deleteMenuItem
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.rendering.web.snapshots.WebScriptStatus
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_play_arrow_20
import dev.marzahn.gloriana.ui.resources.run_scripts_in_chat
import dev.marzahn.gloriana.ui.resources.draw_as_native_for_message
import dev.marzahn.gloriana.ui.resources.draw_as_native_same_as_chat
import dev.marzahn.gloriana.ui.resources.draw_as_web_for_message
import dev.marzahn.gloriana.ui.resources.draw_as_web_same_as_chat
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.resources.ic_call_split_20
import dev.marzahn.gloriana.ui.resources.ic_check_circle_20
import dev.marzahn.gloriana.ui.resources.ic_content_copy_20
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.resources.ic_keyboard_return_20
import dev.marzahn.gloriana.ui.resources.ic_text_select_end_20
import dev.marzahn.gloriana.ui.resources.ic_visibility
import dev.marzahn.gloriana.ui.resources.ic_visibility_off
import dev.marzahn.gloriana.ui.resources.ic_wysiwyg_20
import dev.marzahn.gloriana.ui.resources.message_continue
import dev.marzahn.gloriana.ui.resources.message_copy
import dev.marzahn.gloriana.ui.resources.message_draw_as
import dev.marzahn.gloriana.ui.resources.message_fork
import dev.marzahn.gloriana.ui.resources.message_forking
import dev.marzahn.gloriana.ui.resources.message_hide
import dev.marzahn.gloriana.ui.resources.message_not_while_reply
import dev.marzahn.gloriana.ui.resources.message_not_while_written
import dev.marzahn.gloriana.ui.resources.message_recall
import dev.marzahn.gloriana.ui.resources.message_recall_character_helper
import dev.marzahn.gloriana.ui.resources.message_recall_user_helper
import dev.marzahn.gloriana.ui.resources.message_select
import dev.marzahn.gloriana.ui.resources.message_unhide
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

@Composable
internal fun messageMenu(
  message: ShownMessage,
  context: BubbleContext,
  rendered: RenderedMessage? = null,
): List<MenuGroup> {
  val notWhileWritten = stringResource(Res.string.message_not_while_written)
  val changeBlocked = notWhileWritten.takeIf { message.beingWritten }
  return listOf(
    textGroup(message, context, notWhileWritten, changeBlocked),
    messageGroup(message, context, rendered, changeBlocked),
    fromHereGroup(message, context),
    MenuGroup(listOf(deleteMenuItem { context.actions.chat.on(MessageIntent.AskToDelete(message.id)) })),
  )
}

@Composable
private fun textGroup(
  message: ShownMessage,
  context: BubbleContext,
  notWhileWritten: String,
  changeBlocked: String?,
): MenuGroup {
  val on = context.actions.chat.on
  val id = message.id
  val copyBlocked = notWhileWritten.takeUnless { message.copyable }
  val continueBlocked = stringResource(Res.string.message_not_while_reply).takeIf { context.page.generating }
  return MenuGroup(
    listOfNotNull(
      menuItem(Res.string.message_copy, Res.drawable.ic_content_copy_20, copyBlocked) { context.actions.copy(message) },
      menuItem(Res.string.edit, Res.drawable.ic_edit, changeBlocked) { on(MessageIntent.StartEdit(id)) },
      if (id == context.page.continuable) {
        menuItem(Res.string.message_continue, Res.drawable.ic_text_select_end_20, continueBlocked) {
          on(MessageIntent.Continue(id))
        }
      } else {
        null
      },
    ),
  )
}

@Composable
private fun messageGroup(
  message: ShownMessage,
  context: BubbleContext,
  rendered: RenderedMessage?,
  changeBlocked: String?,
): MenuGroup {
  val on = context.actions.chat.on
  val id = message.id
  val drawnTier = (rendered as? RenderedMessage.Rendered)?.tier
  return MenuGroup(
    listOfNotNull(
      MenuItem(
        label = stringResource(Res.string.message_draw_as),
        icon = Res.drawable.ic_wysiwyg_20,
        onClick = { on(MessageIntent.AskToDrawAs(id)) },
        enabled = changeBlocked == null,
        detail = changeBlocked ?: drawAsValue(context.page.display, id, drawnTier),
      ),
      runScriptsItem(message, context, rendered),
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
    ),
  )
}

@Composable
private fun runScriptsItem(message: ShownMessage, context: BubbleContext, rendered: RenderedMessage?): MenuItem? {
  val javaScript = context.page.display.javaScript
  val streaming = message.look.streaming
  val waiting = remember(rendered, streaming, javaScript) { rendered.scriptWaitsUnder(streaming, javaScript) }
  if (!waiting) return null
  val coordinator = context.rendering.liveCoordinator
  val ownerKey = message.liveOwnerKey
  return menuItem(Res.string.run_scripts_in_chat, Res.drawable.ic_play_arrow_20) {
    context.actions.chat.on(ChatIntent.RunChatScripts(coordinator.goLiveOnceScriptsRun(ownerKey)))
  }
}

private fun RenderedMessage?.scriptWaitsUnder(streaming: Boolean, javaScript: JavaScriptPolicy): Boolean =
  this is RenderedMessage.Rendered &&
    shownTier(streaming) == Tier.Web &&
    javaScript.scriptStatus(tree.containsScript) == WebScriptStatus.AskToRun

@Composable
private fun fromHereGroup(message: ShownMessage, context: BubbleContext): MenuGroup {
  val on = context.actions.chat.on
  val id = message.id
  val recallHelper = stringResource(
    if (message.byUser) Res.string.message_recall_user_helper else Res.string.message_recall_character_helper,
  )
  return MenuGroup(
    listOfNotNull(
      if (context.page.canGoOn) {
        if (context.work.forking) {
          MenuItem(stringResource(Res.string.message_forking), Res.drawable.ic_call_split_20, {}, enabled = false)
        } else {
          menuItem(Res.string.message_fork, Res.drawable.ic_call_split_20) { on(MessageIntent.Fork(id)) }
        }
      } else {
        null
      },
      MenuItem(
        label = stringResource(Res.string.message_recall),
        icon = Res.drawable.ic_keyboard_return_20,
        onClick = { on(MessageIntent.Recall(id)) },
        detail = recallHelper,
      ),
    ),
  )
}

@Composable
private fun drawAsValue(display: ChatDisplayState, messageId: Uuid, drawnTier: Tier?): String {
  val messageOverride = display.messageOverrides[messageId]
  val effective = messageOverride
    ?: display.chatOverride
    ?: if (drawnTier == Tier.Web) RenderingTier.Web else RenderingTier.Native
  val (forMessage, sameAsChat) = when (effective) {
    RenderingTier.Native -> Res.string.draw_as_native_for_message to Res.string.draw_as_native_same_as_chat
    RenderingTier.Web -> Res.string.draw_as_web_for_message to Res.string.draw_as_web_same_as_chat
  }
  return stringResource(if (messageOverride != null) forMessage else sameAsChat)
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
