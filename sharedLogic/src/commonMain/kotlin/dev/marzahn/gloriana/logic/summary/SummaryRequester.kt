package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRead
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.ConnectionTokenFactors
import dev.marzahn.gloriana.logic.connection.TokenFactorUpdate
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.connection.api.TextSection
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.SentSummaryRequest
import dev.marzahn.gloriana.logic.generation.LoggedFailure
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.toRequestFailure
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.personas.PersonaPrompts
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import dev.marzahn.gloriana.logic.tokens.summed
import dev.marzahn.gloriana.logic.variables.VariableRepository
import dev.marzahn.gloriana.logic.variables.VariableSession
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
  private val api: ModelApi,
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
    val connectionId = when (val pick = settings.summaryConnection) {
      SummaryConnection.CurrentChat -> chat.connectionId
      is SummaryConnection.Chosen -> pick.id
    }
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
    var sent = false
    val result = failingAs({ Result.failure(it) }) {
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
      sent = true
      val sections = listOf(
        TextSection(SectionRole.System, promptText),
        TextSection(SectionRole.User, sourceText),
      )
      Result.success(collectReply(sections, chosen, listOf(promptTokens, sourceTokens).summed(), capture))
    }
    return result.getOrElse { cause ->
      problems.record("A summarisation request failed", cause)
      if (sent) markLogFailed(capture, RequestOutcomeFailure.Failed, chosen.connection)
      SummaryReply.Failed(SummaryFailure.Failed)
    }
  }

  private suspend fun collectReply(
    sections: List<PromptSection>,
    chosen: ResolvedConnection,
    sentTokens: TokenCount,
    capture: ContextLogs.RequestCapture,
  ): SummaryReply {
    val arrived = StringBuilder()
    var reportedPromptTokens: Long? = null
    var finish: FinishReason? = null
    var error: ModelApiError? = null
    api.reply(sections, chosen.connection).collect { event ->
      when (event) {
        is ModelEvent.TextDelta -> arrived.append(event.text)
        is ModelEvent.ReasoningDelta -> Unit
        is ModelEvent.Usage -> reportedPromptTokens = event.promptTokens ?: reportedPromptTokens
        is ModelEvent.Finish -> finish = event.reason
        is ModelEvent.Failed -> error = event.error
      }
    }
    reportedPromptTokens?.let { calibrate(chosen, sentTokens, it) }
    val text = arrived.toString().trim()
    val failure = requestOutcomeFailure(error, finish, text.isEmpty(), chosen.connection, capture.id)
    return if (failure != null) {
      markLogFailed(capture, failure, chosen.connection)
      SummaryReply.Failed(failure.summaryFailure)
    } else {
      SummaryReply.Text(text)
    }
  }

  private suspend fun markLogFailed(
    capture: ContextLogs.RequestCapture,
    failure: RequestOutcomeFailure,
    connection: Connection,
  ) {
    capture.failed(failure.requestFailure, LoggedFailure(failure.replyFailure, connection, hadText = false))
  }

  private suspend fun calibrate(chosen: ResolvedConnection, sent: TokenCount, reported: Long) {
    val update = tokenFactors.calibrate(chosen.connection.id, chosen.factor, sent, reported)
    if (update is TokenFactorUpdate.Failed) problems.record("The token factor could not be calibrated", update.cause)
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

private sealed interface RequestOutcomeFailure {
  val summaryFailure: SummaryFailure.Live
  val requestFailure: RequestFailure
  val replyFailure: ReplyFailure

  class Host(val error: ModelApiError, val connection: Connection, val logId: Uuid) : RequestOutcomeFailure {
    override val summaryFailure: SummaryFailure.Live get() = SummaryFailure.Host(error, connection, logId)
    override val requestFailure: RequestFailure get() = error.toRequestFailure()
    override val replyFailure: ReplyFailure get() = ReplyFailure.Host(error)
  }

  data object Refused : RequestOutcomeFailure {
    override val summaryFailure: SummaryFailure.Live = SummaryFailure.Refused
    override val requestFailure: RequestFailure = RequestFailure.Refused
    override val replyFailure: ReplyFailure = ReplyFailure.Refused
  }

  data object Failed : RequestOutcomeFailure {
    override val summaryFailure: SummaryFailure.Live = SummaryFailure.Failed
    override val requestFailure: RequestFailure = RequestFailure.GlorianaProblem
    override val replyFailure: ReplyFailure = ReplyFailure.GlorianaProblem
  }
}

private fun requestOutcomeFailure(
  error: ModelApiError?,
  finish: FinishReason?,
  emptyText: Boolean,
  connection: Connection,
  logId: Uuid,
): RequestOutcomeFailure? = when {
  error != null -> RequestOutcomeFailure.Host(error, connection, logId)
  finish == FinishReason.Unfinished || finish == null ->
    RequestOutcomeFailure.Host(ModelApiError.Unexpected, connection, logId)
  finish == FinishReason.Refused && emptyText -> RequestOutcomeFailure.Refused
  emptyText -> RequestOutcomeFailure.Failed
  else -> null
}
