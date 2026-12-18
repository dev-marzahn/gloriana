package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.UnfinishedWhy
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.tasks.ProcessHold
import dev.marzahn.gloriana.logic.writing.LiveWritingImprovement
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.rendering.pipeline.TierOverrideSource
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import kotlin.uuid.Uuid

sealed interface FailureReason {
  data class Known(val failure: ReplyFailure, val connection: Connection) : FailureReason

  data object AfterRestart : FailureReason
}

sealed interface MessageLook {
  data object Complete : MessageLook

  data object Writing : MessageLook

  data object Continuing : MessageLook

  data class Failed(val reason: FailureReason, val logId: Uuid?) : MessageLook

  data class Unfinished(val why: UnfinishedWhy?) : MessageLook

  val streaming: Boolean get() = this == Writing || this == Continuing
}

data class ShownSwipe(val index: Int, val count: Int) {
  val number: Int get() = index + 1
  val hasPrevious: Boolean get() = number > 1
  val hasNext: Boolean get() = number < count
}

enum class SwipeControlMode {
  SwitchOnly,
  SwitchOrNew,
  ;

  val canMakeNew: Boolean get() = this == SwitchOrNew
}

sealed interface SideFailure {
  val reason: FailureReason
  val logId: Uuid?

  data class NewSwipe(override val reason: FailureReason, override val logId: Uuid?) : SideFailure

  data class Continue(override val reason: FailureReason.Known, override val logId: Uuid?) : SideFailure
}

data class ShownMessage(
  val id: Uuid,
  val byUser: Boolean,
  val text: String,
  val look: MessageLook,
  val hidden: Boolean,
  val swipe: ShownSwipe,
  val swipeControl: SwipeControlMode?,
  val sideFailure: SideFailure?,
  val position: Long?,
  val reasoning: String,
) {
  val beingWritten: Boolean get() = look.streaming
  val copyable: Boolean get() = !beingWritten || text.isNotEmpty()
  val storedSwipes: Int get() = swipe.count
  val shownSwipeIndex: Int get() = swipe.index
}

sealed interface ChatSpeaker {
  val picture: ChatRowPicture

  data class Of(val id: Uuid, val name: String, val avatarPath: String?) : ChatSpeaker {
    override val picture: ChatRowPicture get() = ChatRowPicture.Of(id, name, avatarPath)
  }

  data object Deleted : ChatSpeaker {
    override val picture: ChatRowPicture get() = ChatRowPicture.CharacterDeleted
  }
}

sealed interface ChatNote {
  val endsAtAction: Boolean get() = false

  data class KeysMissing(val connection: Connection) : ChatNote

  data class KeysUnreadable(val connection: Connection, val why: KeysBlocked) : ChatNote

  data object StorageFull : ChatNote

  data object Failed : ChatNote

  data object NotDeleted : ChatNote

  data class NotExported(val export: ExportState.NotSaved) : ChatNote

  data class NotDone(val write: MessageWrite, val storageFull: Boolean) : ChatNote {
    override val endsAtAction: Boolean get() = true
  }

  data class ImpersonateFailed(val failure: ReplyFailure, val connection: Connection) : ChatNote {
    override val endsAtAction: Boolean get() = true
  }

  sealed interface ImproveWriting : ChatNote {
    override val endsAtAction: Boolean get() = true
  }

  data class ImproveWritingFailed(
    val failure: ReplyFailure,
    val connection: Connection,
    val logId: Uuid?,
  ) : ImproveWriting

  data object ImproveWritingNoConnection : ImproveWriting

  data class ImproveWritingKeysMissing(val connection: Connection) : ImproveWriting

  data class ImproveWritingKeysUnreadable(val connection: Connection, val why: KeysBlocked) : ImproveWriting

  data object ImproveWritingNotStarted : ImproveWriting
}

sealed interface KeptLogs {
  data class Known(val ids: Set<Uuid>) : KeptLogs

  data object Unknown : KeptLogs

  fun keeps(id: Uuid?): Boolean = this is Known && id in ids
}

data class ChatDisplayState(
  val chatOverride: RenderingTier? = null,
  val messageOverrides: Map<Uuid, RenderingTier> = emptyMap(),
  val javaScript: JavaScriptPolicy = JavaScriptPolicy(),
  val blockStates: Map<BlockKind, Boolean> = emptyMap(),
  val attachedRegexSets: List<RegexSet> = emptyList(),
  val loadImages: Boolean = false,
) {
  fun overrideSourceFor(messageId: Uuid): TierOverrideSource = when {
    messageId in messageOverrides -> TierOverrideSource.Message
    chatOverride != null -> TierOverrideSource.Chat
    else -> TierOverrideSource.None
  }

  fun effectiveOverrideFor(messageId: Uuid): RenderingTier? =
    messageOverrides[messageId] ?: chatOverride
}

data class ChatPage(
  val chat: Chat,
  val speaker: ChatSpeaker,
  val connection: Connection?,
  val messages: List<ShownMessage>,
  val choices: ChoiceLists,
  val writing: Boolean,
  val processHold: ProcessHold,
  val logs: KeptLogs,
  val impersonation: LiveImpersonation?,
  val lorebooks: ChatLorebooks,
  val summary: ChatSummaryUi,
  val display: ChatDisplayState = ChatDisplayState(),
  val improvement: LiveWritingImprovement? = null,
) {
  val canGoOn: Boolean get() = speaker is ChatSpeaker.Of
  val generating: Boolean
    get() = writing || impersonation is LiveImpersonation.Writing || improvement is LiveWritingImprovement.Writing
  val backgroundRefused: Boolean get() = generating && processHold == ProcessHold.Refused
  val name: String
    get() = when (speaker) {
      is ChatSpeaker.Of -> speaker.name
      ChatSpeaker.Deleted -> chat.title
    }
  val personaName: String get() = choices.personas.firstOrNull { it.id == chat.personaId }?.name.orEmpty()
  val characterNameUnderTitle: String?
    get() = (speaker as? ChatSpeaker.Of)?.name?.takeIf { it != chat.title }
  val retryable: Uuid? get() = messages.lastOrNull()?.takeIf { canGoOn && it.look.retryable }?.id
  val answerable: Uuid?
    get() = messages.lastOrNull()?.takeIf { canGoOn && !generating && it.byUser && !it.hidden }?.id
  val continuable: Uuid?
    get() = messages.lastOrNull()?.takeIf { canGoOn && !it.byUser && !it.hidden && it.text.isNotEmpty() }?.id

  fun liveConnectionName(id: Uuid): String? =
    connection?.takeIf { it.id == id }?.fields?.name
      ?: choices.connections.firstOrNull { it.id == id }?.name
}

private val MessageLook.retryable: Boolean
  get() = this is MessageLook.Failed || this is MessageLook.Unfinished

internal data class ChatHeaderPreview(val id: Uuid, val title: String, val picture: ChatRowPicture)

sealed interface ChatPageState {
  @ConsistentCopyVisibility
  data class Loading internal constructor(internal val header: ChatHeaderPreview? = null) : ChatPageState

  data object CouldNotLoad : ChatPageState

  data object Gone : ChatPageState

  data class Shown(override val page: ChatPage) : ChatPageState

  val page: ChatPage? get() = null
}
