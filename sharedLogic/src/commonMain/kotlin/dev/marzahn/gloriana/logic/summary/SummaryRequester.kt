package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRead
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.ConnectionTokenFactors
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.connection.api.TextSection
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.SentSummaryRequest
import dev.marzahn.gloriana.logic.generation.LoggedFailure
import dev.marzahn.gloriana.logic.generation.ReplyCollector
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyRequest
import dev.marzahn.gloriana.logic.generation.StreamEnd
import dev.marzahn.gloriana.logic.generation.markFailed
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.personas.PersonaPrompts
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import dev.marzahn.gloriana.logic.tokens.summed
import dev.marzahn.gloriana.logic.variables.VariableRepository
import dev.marzahn.gloriana.logic.variables.VariableSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal const val SOURCE_JOIN = "\n\n"

internal class SummarySpeakers(val persona: PersonaInPrompt?, val character: Character?) {
  val personaName: String get() = persona?.name ?: MacroContext.DefaultPersona.name
  val characterName: String get() = character?.fields?.name ?: MacroContext.DefaultCharacter.name
}

internal sealed interface SummaryReply {
  class Text(val text: String) : SummaryReply

  class Failed(val failure: SummaryFailure.Live) : SummaryReply
}

private class ResolvedConnection(val connection: Connection, val factor: TokenFactor)

internal class SummaryRequester(
  private val characters: CharacterLookup,
  private val personas: PersonaPrompts,
  private val connections: ConnectionRepository,
  private val tokenFactors: ConnectionTokenFactors,
  private val collector: ReplyCollector,
  private val tokens: TokenCounter,
  private val windowTokens: WindowTokenCounter,
  private val contextLogs: ContextLogs,
  private val transform: SummarySourceTransform,
  private val moments: MacroMoments,
  private val variables: VariableRepository,
  private val problems: ProblemLog,
  private val clock: UpdatedAtClock,
) {
  suspend fun countWindowTokens(chat: Chat, counted: List<ChatMessage>): Int =
    windowTokens.count(chat, counted).tokens

  suspend fun speakers(chat: Chat): SummarySpeakers = SummarySpeakers(
    persona = personas.persona(chat.personaId),
    character = chat.characterIds.firstOrNull()?.let { readableCharacter(it) },
  )

  suspend fun formatMessages(speakers: SummarySpeakers, messages: List<ChatMessage>): String {
    val characterNames = mutableMapOf<Uuid, String>()
    speakers.character?.let { characterNames[it.id] = it.fields.name }
    return messages.map { message ->
      val speaker = when (message.role) {
        MessageRole.User -> speakers.personaName
        MessageRole.Character -> message.speakingCharacterId?.let { id ->
          characterNames.getOrPut(id) { readableCharacter(id)?.fields?.name ?: speakers.characterName }
        } ?: speakers.characterName
      }
      "$speaker: ${message.shown.text}"
    }.joinToString(SOURCE_JOIN)
  }

  suspend fun request(
    chat: Chat,
    speakers: SummarySpeakers,
    settings: SummarySettings,
    rawSource: String,
  ): SummaryReply {
    val connectionId = settings.summaryConnection.resolve(chat.connectionId)
    val resolved = connectionId?.let { connections.read(it) }
    return when (resolved) {
      null, ConnectionRead.Gone -> SummaryReply.Failed(SummaryFailure.NoConnection)
      ConnectionRead.Unreadable -> SummaryReply.Failed(SummaryFailure.ConnectionUnreadable)
      is ConnectionRead.Readable -> send(
        chat,
        speakers,
        settings.summaryPrompt,
        rawSource,
        ResolvedConnection(
          resolved.connection,
          tokenFactors.factor(resolved.connection.id) ?: TokenFactor.Neutral,
        ),
      )
    }
  }

  private suspend fun send(
    chat: Chat,
    speakers: SummarySpeakers,
    rawPrompt: String,
    rawSource: String,
    chosen: ResolvedConnection,
  ): SummaryReply {
    val capture = contextLogs.capture()
    val arrived = MutableStateFlow(ReplyText.Empty)
    val failure = failingAs({ failedByGloriana(it) }) {
      val promptText = expandPrompt(chat.id, speakers, rawPrompt)
      val transformed = transform.transform(rawSource, chat.id)
      val sourceText = transformed.text
      val model = chosen.connection.fields.model
      val promptTokens = tokens.count(promptText, model, chosen.factor)
      val sourceTokens = tokens.count(sourceText, model, chosen.factor)
      capture.sent(
        SentSummaryRequest(
          chatId = chat.id,
          sentAt = Instant.fromEpochMilliseconds(clock.now()),
          connection = chosen.connection.fields,
          characterName = speakers.characterName,
          promptText = promptText,
          promptTokens = promptTokens,
          sourceText = sourceText,
          sourceTokens = sourceTokens,
          regexScripts = transformed.regexScripts,
          failedRegexScripts = transformed.failedRegexScripts,
        ),
      )
      val sections = listOf(
        TextSection(SectionRole.System, promptText),
        TextSection(SectionRole.User, sourceText),
      )
      val sentTokens = listOf(promptTokens, sourceTokens).summed()
      collector.collect(ReplyRequest(sections, chosen.connection, chosen.factor, sentTokens), arrived)
        .failureToSummarise(arrived.value.text)
    }
    val text = arrived.value.text
    if (failure == null) return SummaryReply.Text(text.trim())
    capture.markFailed(LoggedFailure(failure, chosen.connection, hadText = text.isNotEmpty()))
    return SummaryReply.Failed(SummaryFailure.RequestFailed(failure, chosen.connection, capture.id))
  }

  private fun failedByGloriana(cause: Exception): ReplyFailure {
    problems.record("A summarisation request failed", cause)
    return ReplyFailure.GlorianaProblem
  }

  private suspend fun expandPrompt(chatId: Uuid, speakers: SummarySpeakers, rawPrompt: String): String {
    val context = MacroContext.inChat(
      character = speakers.character?.fields,
      characterPronouns = speakers.character?.pronouns,
      persona = speakers.persona,
      moment = moments.now(),
      chatId = chatId,
      variables = VariableSession(variables.inChat(chatId)),
    )
    return rawPrompt.expandMacros(context)
  }

  private suspend fun readableCharacter(id: Uuid): Character? =
    (characters.character(id) as? StoredCharacter.Readable)?.character
}

private fun StreamEnd.failureToSummarise(text: String): ReplyFailure? = when (this) {
  is StreamEnd.Failed -> ReplyFailure.Host(error)
  is StreamEnd.Finished -> when (reason) {
    FinishReason.Refused -> ReplyFailure.Refused
    FinishReason.MaxTokens -> ReplyFailure.SummaryTooLong
    FinishReason.Unfinished -> ReplyFailure.EndedEarly
    FinishReason.Completed -> ReplyFailure.GlorianaProblem.takeIf { text.isBlank() }
  }
}
