package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.RecallUndo
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import kotlin.uuid.Uuid

sealed interface MessageIntent : ChatIntent {
  sealed interface Editing : MessageIntent

  data class Typed(val text: String) : Editing

  data object SaveEdit : Editing

  data object CancelEdit : Editing

  data object DiscardEdit : Editing

  data class Copied(val what: CopiedText) : MessageIntent

  data object Undo : MessageIntent

  data object UndoImproveWriting : MessageIntent

  data object RetryWrite : MessageIntent

  sealed interface Acting : MessageIntent

  data class StartEdit(val id: Uuid) : Acting

  data class Continue(val id: Uuid) : Acting

  data class NewSwipe(val id: Uuid) : Acting

  data class RetrySide(val id: Uuid) : Acting

  data class ShowSwipe(val id: Uuid, val index: Int) : Acting

  data class SetHidden(val id: Uuid, val hidden: Boolean) : Acting

  data class Recall(val id: Uuid) : Acting

  data class Fork(val id: Uuid) : Acting

  data class AskToDelete(val id: Uuid) : Acting

  sealed interface Drawing : Acting

  data class AskToDrawAs(val id: Uuid) : Drawing

  data class SetDrawAs(val id: Uuid, val tier: RenderingTier?) : Drawing

  data object ConfirmDelete : Acting

  sealed interface Composer : MessageIntent

  data object Impersonate : Composer

  data object ImproveWriting : Composer

  sealed interface Selecting : Acting

  data class Select(val id: Uuid) : Selecting

  data class Toggle(val id: Uuid) : Selecting

  data class SelectThrough(val id: Uuid) : Selecting

  data object SelectAll : Selecting

  data object LeaveSelection : Selecting

  data class HideSelected(val hidden: Boolean) : Selecting

  data object AskToDeleteSelected : Selecting
}

sealed interface CopiedText {
  data object OneMessage : CopiedText

  data object Link : CopiedText

  data class Selection(val count: Int) : CopiedText
}

sealed interface MessageWrite {
  data class Edit(val id: Uuid) : MessageWrite

  data class Recall(val id: Uuid) : MessageWrite

  data class Fork(val id: Uuid) : MessageWrite

  class PutBack(val undo: RecallUndo) : MessageWrite

  sealed interface Stored : MessageWrite

  data class Hide(val ids: Set<Uuid>, val hidden: Boolean) : Stored

  data class Delete(val ids: Set<Uuid>) : Stored

  data class SwitchSwipe(val id: Uuid, val index: Int) : Stored

  data class DrawAs(val id: Uuid, val tier: RenderingTier?) : Stored

  data class ChatTierOverride(val tier: RenderingTier?) : Stored

  data class ChatScriptsAllowed(val allowed: Boolean) : Stored
}

data class MessageEdit(
  val id: Uuid,
  val original: String,
  val typed: String,
  val saving: Boolean,
  val empty: Boolean,
) {
  val changed: Boolean get() = typed != original
}

data class Selection(val ids: Set<Uuid>, val lastPicked: Uuid?)

data class RecallBox(val count: Int, val tookReply: Boolean)

data class MessageWorkUi(
  val editing: MessageEdit?,
  val selection: Selection?,
  val recalled: RecallBox?,
  val forking: Boolean,
  val improved: Boolean,
) {
  companion object {
    val Idle = MessageWorkUi(editing = null, selection = null, recalled = null, forking = false, improved = false)
  }
}
