package dev.marzahn.gloriana.logic.writing

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRead
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.ConnectionTokenFactors
import dev.marzahn.gloriana.logic.connection.api.SecretsCheck
import dev.marzahn.gloriana.logic.generation.ChatTaskLauncher
import dev.marzahn.gloriana.logic.generation.ClaimedStart
import dev.marzahn.gloriana.logic.generation.LiveReplies
import dev.marzahn.gloriana.logic.generation.withWriting
import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

private sealed interface PreparedImprovement {
  class Ready(val material: ReadyImprovement) : PreparedImprovement

  class Refused(val result: WritingStartResult) : PreparedImprovement
}

class WritingImprover internal constructor(
  private val settings: WritingSettingsStore,
  private val chats: ChatRepository,
  private val connections: ConnectionRepository,
  private val tokenFactors: ConnectionTokenFactors,
  private val secrets: SecretsCheck,
  private val run: WritingRun,
  private val live: LiveReplies,
  private val launcher: ChatTaskLauncher,
) {
  private val settled = live.settledByChat.register<LiveWritingImprovement>()

  val improvements: Flow<Map<Uuid, LiveWritingImprovement>> =
    settled.flow.withWriting(live.running) { running ->
      running.filterIsInstance<RunningWritingImprovement>().map { it.writing }
    }

  suspend fun improve(chatId: Uuid, draft: String): WritingStartResult {
    if (draft.isBlank()) return WritingStartResult.NothingToImprove
    return launcher.start(chatId, alreadyRunning = WritingStartResult.GenerationRunning) {
      when (val prepared = prepare(chatId)) {
        is PreparedImprovement.Refused -> ClaimedStart.Refused(prepared.result)
        is PreparedImprovement.Ready -> {
          val active = RunningWritingImprovement(chatId, originalDraft = draft)
          dismiss(chatId)
          ClaimedStart.Launch(
            generation = active,
            result = WritingStartResult.Started,
            notice = TaskNotice.ImproveWriting(chatId),
            onBackgroundTimeOut = { settleCutOff(active) },
            write = { writeAndSettle(active, prepared.material) },
          )
        }
      }
    }
  }

  fun stop(chatId: Uuid) = live.stop(chatId)

  fun dismiss(chatId: Uuid) = settled.change { it - chatId }

  private suspend fun prepare(chatId: Uuid): PreparedImprovement {
    val chat = chats.chat(chatId).first()
    val currentSettings = settings.current()
    val connectionId = currentSettings.connection.resolve(chat?.connectionId)
    return when {
      chat == null -> PreparedImprovement.Refused(WritingStartResult.ChatGone)
      connectionId == null -> PreparedImprovement.Refused(WritingStartResult.NoConnection)
      else -> prepareConnection(connectionId, currentSettings.prompt)
    }
  }

  private suspend fun prepareConnection(connectionId: Uuid, prompt: String): PreparedImprovement =
    when (val read = connections.read(connectionId)) {
      ConnectionRead.Gone -> PreparedImprovement.Refused(WritingStartResult.ConnectionGone)
      ConnectionRead.Unreadable -> PreparedImprovement.Refused(WritingStartResult.ConnectionUnreadable)
      is ConnectionRead.Readable -> {
        val refusal = secrets.refusal(read.connection)
        if (refusal != null) {
          PreparedImprovement.Refused(WritingStartResult.KeysNotReady(read.connection, refusal))
        } else {
          val factor = tokenFactors.factor(read.connection.id) ?: TokenFactor.Neutral
          PreparedImprovement.Ready(ReadyImprovement(read.connection, factor, prompt))
        }
      }
    }

  private suspend fun writeAndSettle(active: RunningWritingImprovement, ready: ReadyImprovement) {
    val end = run.firstEnd(active, ready)
    withContext(NonCancellable) {
      if (active.endsWith(end)) show(active, ready.connection, end)
    }
  }

  private fun settleCutOff(active: RunningWritingImprovement) {
    if (active.endsWith(WritingEnd.Stopped)) {
      settled.change { it + (active.chatId to LiveWritingImprovement.Stopped(active.originalDraft)) }
    }
  }

  private fun show(active: RunningWritingImprovement, connection: Connection, end: WritingEnd) {
    val next = when (end) {
      WritingEnd.ChatRemoved -> null
      WritingEnd.Stopped -> LiveWritingImprovement.Stopped(active.originalDraft)
      is WritingEnd.Improved -> LiveWritingImprovement.Improved(active.originalDraft, end.text)
      is WritingEnd.Failed -> LiveWritingImprovement.Failed(active.originalDraft, end.failure, connection, end.logId)
    }
    settled.change { shown -> next?.let { shown + (active.chatId to it) } ?: (shown - active.chatId) }
  }
}
