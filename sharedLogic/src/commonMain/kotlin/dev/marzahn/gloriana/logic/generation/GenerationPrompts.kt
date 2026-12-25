package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.contextlog.RequestHeader
import dev.marzahn.gloriana.logic.contextlog.SentRequest
import dev.marzahn.gloriana.logic.prompt.ChatInPrompt
import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.prompt.PromptSummary
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.variables.VariableRepository
import dev.marzahn.gloriana.logic.variables.VariableSession
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class GenerationPrompts(
  private val assembly: PromptAssembly,
  private val snippets: SnippetRepository,
  private val moments: MacroMoments,
  private val variables: VariableRepository,
) {
  suspend fun assembled(generation: RunningGeneration): SentRequest {
    val material = generation.material
    val snapshot = snippets.promptHistory(generation.chatId)
    val source = material.prompt.copy(summary = PromptSummary.from(snapshot.summary))
    val history = generation.history(snapshot.messages)
    val moment = moments.now()
    val prompt = assembly.assemble(
      source,
      ChatInPrompt(generation.chatId, history, variables.inChat(generation.chatId)),
      generation.ask,
      moment,
      material.target,
    )
    return SentRequest(
      RequestHeader(
        generation.chatId,
        Instant.fromEpochMilliseconds(moment.clock.epochMillis),
        material.connection.fields,
      ),
      generation.requestKind,
      material.preset.name,
      source,
      greetingId = history.firstOrNull { it.isGreeting }?.id,
      prompt,
    )
  }

  suspend fun macrosForNewMessage(chatId: Uuid, source: PromptSource): MacroContext {
    val session = VariableSession(variables.inChat(chatId))
    val withSummary = source.copy(summary = PromptSummary.from(snippets.summarySnapshot(chatId)))
    return withSummary.macroContext(moments.now(), chatId, session)
  }
}
