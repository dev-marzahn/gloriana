package dev.marzahn.gloriana.logic.summary

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

internal class ChatStepQueue(private val state: SummaryRunState) {
  private val gate = Mutex()
  private var nextToken = 0L
  private val running = mutableMapOf<Uuid, Long>()
  private val summaryAsks = mutableMapOf<Uuid, MutableSet<SummarySetupFingerprint>>()
  private val regenerations = mutableMapOf<Uuid, ArrayDeque<Uuid>>()

  suspend fun askIfRunning(chatId: Uuid, setup: SummarySetupFingerprint): Boolean = gate.withLock {
    val isRunning = chatId in running
    if (isRunning) summaryAsks.getOrPut(chatId) { mutableSetOf() }.add(setup)
    isRunning
  }

  suspend fun startIf(chatId: Uuid, isWanted: suspend () -> Boolean): Long? = gate.withLock {
    if (isWanted()) startIfIdle(chatId) else null
  }

  suspend fun startRegeneration(chatId: Uuid, snippetId: Uuid): Long? = gate.withLock {
    val queued = regenerations.getOrPut(chatId) { ArrayDeque() }
    if (snippetId !in queued) queued.addLast(snippetId)
    startIfIdle(chatId)
  }

  private fun startIfIdle(chatId: Uuid): Long? {
    if (chatId in running) return null
    val token = ++nextToken
    running[chatId] = token
    state.markActive(chatId)
    return token
  }

  suspend fun nextRegeneration(chatId: Uuid): Uuid? = gate.withLock {
    val queued = regenerations[chatId] ?: return@withLock null
    val next = queued.removeFirstOrNull()
    if (queued.isEmpty()) regenerations.remove(chatId)
    next
  }

  suspend fun answerSummaryAsks(chatId: Uuid) {
    gate.withLock { summaryAsks.remove(chatId) }
  }

  suspend fun finishUnlessAsked(chatId: Uuid, token: Long, stoppedBy: SummarySetupFingerprint?): Boolean =
    gate.withLock {
      val isAsked = chatId in regenerations || summaryAsks[chatId].orEmpty().any { it != stoppedBy }
      if (!isAsked) release(chatId, token)
      !isAsked
    }

  suspend fun releaseIfCurrent(chatId: Uuid, token: Long) = gate.withLock { release(chatId, token) }

  private fun release(chatId: Uuid, token: Long) {
    if (running[chatId] != token) return
    running.remove(chatId)
    summaryAsks.remove(chatId)
    regenerations.remove(chatId)
    state.markIdle(chatId)
  }
}
