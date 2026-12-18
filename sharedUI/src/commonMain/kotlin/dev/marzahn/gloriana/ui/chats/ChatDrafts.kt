package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

class ChatDrafts {
  private val fields = mutableStateMapOf<Uuid, TextFieldState>()
  private val held = mutableStateMapOf<Uuid, String>()

  val unsent: Flow<Map<Uuid, String>> = snapshotFlow {
    fields.mapValues { (chatId, field) -> held[chatId] ?: field.text.toString() }
      .filterValues(String::isNotBlank)
  }

  fun field(chatId: Uuid): TextFieldState = fields.getOrPut(chatId, ::TextFieldState)

  fun current(chatId: Uuid): String = fields[chatId]?.text?.toString().orEmpty()

  fun draftForSave(chatId: Uuid): String = held[chatId] ?: current(chatId)

  fun holdAside(chatId: Uuid, draft: String) {
    held[chatId] = draft
  }

  fun releaseAside(chatId: Uuid) {
    held.remove(chatId)
  }

  fun holds(chatId: Uuid): Boolean = chatId in fields

  fun clear(chatId: Uuid) {
    fields[chatId]?.clearText()
  }

  fun putBack(chatId: Uuid, text: String) {
    field(chatId).edit { insert(0, text) }
  }

  fun leave(chatId: Uuid) {
    if (chatId !in held && current(chatId).isEmpty()) fields.remove(chatId)
  }

  fun forget(chatId: Uuid) {
    held.remove(chatId)
    fields.remove(chatId)
  }
}

internal class SavedDrafts(
  private val drafts: ChatDrafts,
  private val saved: SavedStateHandle,
  private val scope: CoroutineScope,
) : AutoCloseable {
  private var saving: Job? = null
  private var followed: Uuid? = null

  fun follow(chatId: Uuid) {
    close()
    val key = savedDraftKey(chatId)
    val field = drafts.field(chatId)
    val kept = saved.get<String>(key)
    if (field.text.isEmpty() && kept != null) field.setTextAndPlaceCursorAtEnd(kept)
    followed = chatId
    saving = scope.launch {
      snapshotFlow { drafts.draftForSave(chatId) }.collect { text ->
        if (text.isEmpty()) saved.remove<String>(key) else saved[key] = text
      }
    }
  }

  fun forget(chatId: Uuid) {
    if (followed == chatId) stopSaving()
    saved.remove<String>(savedDraftKey(chatId))
    drafts.forget(chatId)
  }

  override fun close() {
    followed?.let(drafts::leave)
    stopSaving()
  }

  private fun stopSaving() {
    saving?.cancel()
    saving = null
    followed = null
  }
}

internal fun savedDraftKey(chatId: Uuid) = "draft:$chatId"
