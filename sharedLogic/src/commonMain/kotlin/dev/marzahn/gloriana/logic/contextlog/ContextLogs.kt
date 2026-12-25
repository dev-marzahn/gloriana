package dev.marzahn.gloriana.logic.contextlog

import androidx.room.PooledConnection
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.generation.LoggedFailure
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.LogsOfChats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

private const val LOGS_PER_CHAT = 20
private const val LOG_FILE_CAP_BYTES = 100L * 1024L * 1024L

data class ContextLogLimits(val perChat: Int = LOGS_PER_CHAT, val fileBytes: Long = LOG_FILE_CAP_BYTES)

internal data class RegexRewriteLog(
  val rewrittenBy: List<RewrittenByRegex>,
  val failed: List<FailedRegexScript>,
) {
  val isEmpty: Boolean get() = rewrittenBy.isEmpty() && failed.isEmpty()

  companion object {
    val None = RegexRewriteLog(emptyList(), emptyList())
  }
}

class ContextLogs internal constructor(
  private val database: ContextLogDatabase,
  private val problems: ProblemLog,
  private val ids: IdFactory,
  private val limits: ContextLogLimits = ContextLogLimits(),
) : LogsOfChats {
  private val dao = database.contextLogDao()
  private val heldFailures = MutableStateFlow(emptyMap<Uuid, LoggedFailure>())

  fun logs(chatId: Uuid): Flow<List<ContextLogSummary>> =
    dao.summaries(chatId).map { rows -> rows.map { it.toSummary() } }

  fun log(id: Uuid): Flow<ContextLog?> = dao.log(id).map { it?.toLog() }

  fun failureOf(id: Uuid): Flow<LoggedFailure?> = heldFailures.map { it[id] }.distinctUntilChanged()

  internal fun capture() = RequestCapture(ids.newId())

  internal inner class RequestCapture(val id: Uuid) {
    suspend fun sent(request: SentRequest) = record(request.logged(id))

    suspend fun sent(request: SentSummaryRequest) = record(request.logged(id))

    suspend fun sent(request: SentWritingRequest) = record(request.logged(id))

    suspend fun rewritten(record: RegexRewriteLog) = recordRegexRewrite(id, record)

    suspend fun failed(failure: RequestFailure, held: LoggedFailure) =
      writing("A context log could not be marked failed") {
        dao.markFailed(id, failure)
        heldFailures.update { it + (id to held) }
        keepHeldOfKeptLogs()
      }
  }

  internal suspend fun recordRegexRewrite(id: Uuid, record: RegexRewriteLog) {
    if (record.isEmpty) return
    writing("A context log could not record regex rewrites") {
      database.useWriterConnection { connection ->
        connection.immediateTransaction {
          val existing = dao.find(id) ?: return@immediateTransaction
          val current = existing.toLog()
          val updated = current.copy(
            rewrittenByRegexScripts = (current.rewrittenByRegexScripts + record.rewrittenBy).distinct(),
            failedRegexScripts = current.failedRegexScripts + record.failed,
          )
          dao.updateDetails(id, updated.toEntity().details)
        }
      }
    }
  }

  private suspend fun record(log: ContextLog) = writing("A context log could not be written") {
    val entity = log.toEntity()
    database.useWriterConnection { connection ->
      connection.immediateTransaction {
        dao.insert(entity)
        dao.keepNewest(entity.summary.chatId, limits.perChat)
        dropOldestWhileOverCap(connection)
      }
    }
    keepHeldOfKeptLogs()
  }

  private tailrec suspend fun dropOldestWhileOverCap(connection: PooledConnection) {
    if (connection.usedBytes() > limits.fileBytes && dao.deleteOldest() > 0) dropOldestWhileOverCap(connection)
  }

  override suspend fun removeOf(chatIds: Set<Uuid>) =
    writing("A deleted chat's context logs could not be removed") {
      if (chatIds.isNotEmpty()) dao.deleteOf(chatIds)
      keepHeldOfKeptLogs()
    }

  internal suspend fun keepOnlyLogsOf(existingChats: suspend () -> Set<Uuid>) =
    writing("Context logs of deleted chats could not be removed") {
      val gone = dao.chatIds().toSet() - existingChats()
      if (gone.isNotEmpty()) dao.deleteOf(gone)
      keepHeldOfKeptLogs()
    }

  private suspend fun keepHeldOfKeptLogs() {
    val held = heldFailures.value.keys
    if (held.isEmpty()) return
    val kept = dao.existing(held).toSet()
    heldFailures.update { failures -> failures.filterKeys { it in kept || it !in held } }
  }

  private suspend fun writing(problem: String, write: suspend () -> Unit) =
    failingAs({ problems.record(problem, it) }, write)
}

private suspend fun PooledConnection.usedBytes(): Long =
  (pragma("page_count") - pragma("freelist_count")) * pragma("page_size")

private suspend fun PooledConnection.pragma(name: String): Long =
  usePrepared("PRAGMA $name") { statement ->
    statement.step()
    statement.getLong(0)
  }
