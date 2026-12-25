package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebookEdits
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_settings_not_changed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

private class CreatedConnectionWait(
  val then: () -> Unit,
  val form: ConnectionRoute.New,
  val connectionBefore: Uuid?,
  val watching: Job,
)

private fun Uuid?.isNewSince(before: Uuid?) = this != null && this != before

private class CreatedConnectionWaits(private val chats: ChatRepository, private val scope: CoroutineScope) {
  private val held = MutableStateFlow<CreatedConnectionWait?>(null)

  val awaitedForm: Flow<ConnectionRoute.New?> = held.map { it?.form }

  fun await(chatId: Uuid, form: ConnectionRoute.New, connectionBefore: Uuid?, then: () -> Unit) {
    drop()
    val watching = scope.launch(start = CoroutineStart.LAZY) {
      chats.chat(chatId).first { it?.connectionId.isNewSince(connectionBefore) }
      take(form)?.then?.invoke()
    }
    held.value = CreatedConnectionWait(then, form, connectionBefore, watching)
    watching.start()
  }

  fun formClosed(chatId: Uuid, form: ConnectionRoute.New) {
    val wait = held.value?.takeIf { it.form == form } ?: return
    wait.watching.cancel()
    scope.launch {
      val connection = chats.chat(chatId).first()?.connectionId
      val taken = take(form) ?: return@launch
      if (connection.isNewSince(taken.connectionBefore)) taken.then()
    }
  }

  fun drop() {
    held.value?.watching?.cancel()
    held.value = null
  }

  private fun take(form: ConnectionRoute.New): CreatedConnectionWait? =
    held.value?.takeIf { it.form == form }?.also { held.value = null }
}

internal class ChatPicks(
  private val chats: ChatRepository,
  private val connections: ConnectionRepository,
  private val lorebooks: ChatLorebookEdits,
  private val shown: ShownChat,
) {
  private val afterConnectionPicked = PendingAnswer(shown.scope)
  private val afterConnectionCreated = CreatedConnectionWaits(chats, shown.scope)

  val awaitedConnectionForm: Flow<ConnectionRoute.New?> = afterConnectionCreated.awaitedForm

  fun pick(page: ChatPage, intent: ChatIntent.Picking) {
    when (intent) {
      is ChatIntent.Change -> {
        afterConnectionCreated.drop()
        shown.scope.launch { changed(page.chat.id, intent.kind.change(intent.id)) }
      }
      is ChatIntent.ChangeLorebook ->
        page.lorebooks.named(intent.id)?.let { lorebooks.make(page.chat.id, it, intent.change) }
      ChatIntent.ForgetLorebookFailure -> lorebooks.forgetFailure(page.chat.id)
    }
  }

  fun askForConnection(then: () -> Unit) = afterConnectionPicked.ask(then) {
    val none = connections.connections().first().isEmpty()
    shown.onceNothingIsAsked {
      shown.ask.value = if (none) ChatAsk.NoConnectionYet else ChatAsk.PickConnectionToSend
    }
  }

  fun answer(chatId: Uuid, answer: ChatIntent.ConnectionAnswer, connectionBefore: Uuid?) {
    when (answer) {
      is ChatIntent.SendWith -> sendWith(chatId, answer.connectionId)
      is ChatIntent.CreateConnection ->
        takeAnswered()?.let { afterConnectionCreated.await(chatId, answer.form, connectionBefore, it) }
      is ChatIntent.ConnectionFormClosed -> afterConnectionCreated.formClosed(chatId, answer.form)
    }
  }

  fun forgetPending() {
    afterConnectionPicked.forget()
    afterConnectionCreated.drop()
  }

  private fun sendWith(chatId: Uuid, connectionId: Uuid) {
    val then = takeAnswered() ?: return
    shown.scope.launch {
      if (changed(chatId, PickerKind.Connection.change(connectionId))) then()
    }
  }

  private fun takeAnswered(): (() -> Unit)? {
    val then = afterConnectionPicked.take()
    shown.ask.value = null
    return then
  }

  private suspend fun changed(chatId: Uuid, change: ChatSettingChange): Boolean =
    when (chats.change(chatId, change)) {
      ChatChangeResult.Changed -> true
      ChatChangeResult.ChatGone -> false
      ChatChangeResult.PickedGone, ChatChangeResult.Failed -> {
        shown.say(getString(Res.string.chat_settings_not_changed))
        false
      }
    }
}
