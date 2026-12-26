package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.rendering.storage.ChatScriptsAllowed
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.settings.JavaScriptLevels
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.isAllowedOrFalse
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.state.StoredReads
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlin.uuid.Uuid

internal class JavaScriptPolicySource(
  private val levels: JavaScriptLevels,
  private val gate: JavaScriptGate,
  private val chatScriptsAllowed: ChatScriptsAllowed,
) {
  private val gateReads = StoredReads.states(loading = false, failed = false)

  fun of(chatId: Uuid): Flow<JavaScriptPolicy> = combine(
    levels.level.fallingBackTo(JavaScriptLevel.Off),
    chatScriptsAllowed.observe(chatId).fallingBackTo(false),
    gateReads.follow(key = Unit) { flow { emit(gate.isAllowedOrFalse()) } },
    ::JavaScriptPolicy,
  )
}
