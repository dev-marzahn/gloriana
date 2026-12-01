package dev.marzahn.gloriana.ui.chats

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

internal class MessageSelecting(private val state: MutableStateFlow<MessageWorkUi>) {
  private var selection: Selection?
    get() = state.value.selection
    set(value) = state.update { it.copy(selection = value?.takeIf { picked -> picked.ids.isNotEmpty() }) }

  fun on(
    page: ChatPage,
    intent: MessageIntent.Selecting,
    write: (MessageWrite.Stored) -> Unit,
    askToDelete: (Set<Uuid>) -> Unit,
  ) {
    val shown = page.selectedOf(selection)
    when (intent) {
      is MessageIntent.Select -> selection = Selection(setOf(intent.id), intent.id)
      is MessageIntent.Toggle -> selection = Selection(shown.map { it.id }.toSet().toggled(intent.id), intent.id)
      is MessageIntent.SelectThrough -> selection = selectedThrough(page, intent.id)
      MessageIntent.SelectAll -> selection = Selection(page.messages.map { it.id }.toSet(), selection?.lastPicked)
      MessageIntent.LeaveSelection -> selection = null
      is MessageIntent.HideSelected -> {
        val targets = shown.filter { !it.beingWritten && it.hidden != intent.hidden }.map { it.id }.toSet()
        if (targets.isNotEmpty()) write(MessageWrite.Hide(targets, intent.hidden))
      }
      MessageIntent.AskToDeleteSelected -> askToDelete(shown.map { it.id }.toSet())
    }
  }

  private fun selectedThrough(page: ChatPage, id: Uuid): Selection {
    val ids = page.messages.map { it.id }
    val to = ids.indexOf(id)
    val from = selection?.lastPicked?.let(ids::indexOf)?.takeIf { it >= 0 } ?: to
    val range = ids.subList(minOf(from, to), maxOf(from, to) + 1)
    return Selection(selection?.ids.orEmpty() + range, id)
  }
}

internal fun ChatPage.selectedOf(selection: Selection?): List<ShownMessage> =
  selection?.let { picked -> messages.filter { it.id in picked.ids } }.orEmpty()

private fun Set<Uuid>.toggled(id: Uuid): Set<Uuid> = if (id in this) this - id else this + id
