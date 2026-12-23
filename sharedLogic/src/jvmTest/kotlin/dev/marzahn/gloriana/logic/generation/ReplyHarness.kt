package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.CharacterDeletes
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.chat.storage.ChatSummaryMessages
import dev.marzahn.gloriana.logic.chat.LeftoverDraftsAtStart
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.GlobalModelSettings
import dev.marzahn.gloriana.logic.connection.HeaderDraft
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.connection.draft
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.connection.api.SecretsCheck
import dev.marzahn.gloriana.logic.connection.api.StubHostReplies
import dev.marzahn.gloriana.logic.connection.api.TEST_KEY
import dev.marzahn.gloriana.logic.connection.api.VaultModelApi
import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import dev.marzahn.gloriana.logic.regexscripts.ChatMacroContexts
import dev.marzahn.gloriana.logic.regexscripts.ChatRegexScripts
import dev.marzahn.gloriana.logic.regexscripts.MessageRegexRewriter
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptSession
import kotlinx.coroutines.Dispatchers
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoments
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.storage.ChatsWithCharacter
import dev.marzahn.gloriana.logic.storage.DatabaseOpenedAtStart
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SummaryJobRunner
import dev.marzahn.gloriana.logic.summary.SummaryRequester
import dev.marzahn.gloriana.logic.summary.SummaryScheduler
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.logic.summary.SummarySourceTransform
import dev.marzahn.gloriana.logic.summary.SummaryWarnings
import dev.marzahn.gloriana.logic.summary.WindowTokenCounter
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.logic.tasks.KeepAliveLosses
import dev.marzahn.gloriana.logic.tasks.TaskHold
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import dev.marzahn.gloriana.logic.tokens.CountCache
import dev.marzahn.gloriana.logic.template.ejs.ejsInTests
import dev.marzahn.gloriana.logic.tokens.JTokkitTokens
import dev.marzahn.gloriana.logic.tokens.LocalTokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.writing.WritingImprover
import dev.marzahn.gloriana.logic.writing.WritingRun
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

internal fun JsonObject.texts(key: String): List<String> =
  this[key]?.jsonArray?.map { it.jsonObject.getValue("content").jsonPrimitive.content }.orEmpty()

private fun JsonObject.text(key: String): List<String> = listOfNotNull(this[key]?.jsonPrimitive?.content)

internal fun promptText(request: JsonObject): String {
  val body = request.getValue("body").jsonObject
  return (body.text("system") + body.text("instructions") + body.texts("messages") + body.texts("input"))
    .joinToString("\n\n")
}

class LosableKeepAlive : KeepAlive {
  @Volatile
  var losses: KeepAliveLosses? = null

  @Volatile
  var failsToStart = false

  override suspend fun start(shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses) {
    check(!failsToStart) { "The keep-alive could not start" }
    this.losses = losses
  }

  @Volatile
  var onStop: () -> Unit = {}

  override fun stop() = onStop()

  override fun holdWhileRunning() = TaskHold {}
}

internal class ReplyGate {
  private val limit = MutableStateFlow<Int?>(null)

  fun open() {
    limit.value = null
  }

  fun close(textsLetThrough: Int = 0) {
    limit.value = textsLetThrough
  }

  fun holding(api: ModelApi) = ModelApi { sections, connection ->
    flow {
      var texts = 0
      api.reply(sections, connection).collect { event ->
        if (event is ModelEvent.TextDelta && event.text.isNotEmpty()) {
          limit.first { it == null || texts < it }
          texts++
        }
        emit(event)
      }
    }
  }
}

internal class ReplyHarness(
  directory: Path,
  saveInterval: Duration = 100.milliseconds,
  summaryTokens: TokenCounter? = null,
  modelApi: ((ModelApi) -> ModelApi) = { it },
) : AutoCloseable {
  val stub = StubHostReplies(directory, delay = 2.seconds)
  val library = ChatLibrary(directory.resolve("library"))
  val lorebooks = LorebookLibrary(library)
  val problems: MutableList<String> = CopyOnWriteArrayList()
  val keepAlive = LosableKeepAlive()
  private val log = ProblemLog { message, _ -> problems += message }
  private val scope = ApplicationScope { problems += "Escaped: $it" }
  private val connections = library.connections
  val gate = ReplyGate()
  private val api =
    gate.holding(modelApi(VaultModelApi(connections.vault, GlobalModelSettings(connections.settings), stub.replies)))
  private val live = LiveReplies()
  val tokenFactors = connections.tokenFactors
  val tokenCounter = LocalTokenCounter(JTokkitTokens(CountCache(capacity = 100)))
  val assembly = PromptAssembly(tokenCounter, ejsInTests)
  private val tasks = TaskRunner(scope, keepAlive)
  private val collector = ReplyCollector(api, tokenFactors, log)
  private val replyStream = ReplyStream(collector, library.replyRows, log, saveInterval)
  private val requestRun = ChatRequestRun(library.repository, library.contextLogs, log)
  private val taskLauncher = ChatTaskLauncher(tasks, live)
  private val summaryLibrarySettings = LibrarySettings(library.database, UpdatedAtClock(library.clock))
  val summarySettings = SummarySettingsStore(
    library.database,
    summaryLibrarySettings,
    connections.lookup,
  )
  val writingSettings = connections.writingSettings
  val writingImprover = WritingImprover(
    settings = writingSettings,
    chats = library.repository,
    connections = connections.repository,
    tokenFactors = tokenFactors,
    secrets = SecretsCheck(connections.vault),
    run = WritingRun(
      runner = requestRun,
      collector = collector,
      tokens = tokenCounter,
      clock = UpdatedAtClock(library.clock),
    ),
    live = live,
    launcher = taskLauncher,
  )
  private val snippetWrites = SnippetWrites(
    library.database,
    library.database.snippetDao(),
    UuidV7IdFactory,
    UpdatedAtClock(library.clock),
    ChatSummaryMessages(library.database.chatDao()),
  )
  val windowTokens = WindowTokenCounter(connections.repository, tokenFactors, summaryTokens ?: tokenCounter)
  val snippets = SnippetRepository(
    library.database,
    library.database.snippetDao(),
    snippetWrites,
    library.repository,
    summarySettings,
    windowTokens,
  )
  val summaryScheduler = SummaryScheduler(
    SummaryJobRunner(
      chats = library.repository,
      snippets = snippets,
      writes = snippetWrites,
      settings = summarySettings,
      requester = SummaryRequester(
        characters = library.characters.lookup,
        personas = library.personas.prompts,
        connections = connections.repository,
        tokenFactors = tokenFactors,
        collector = collector,
        tokens = summaryTokens ?: tokenCounter,
        windowTokens = WindowTokenCounter(connections.repository, tokenFactors, summaryTokens ?: tokenCounter),
        contextLogs = library.contextLogs,
        transform = SummarySourceTransform.Identity,
        moments = fixedMoments,
        variables = library.variables,
        problems = log,
        clock = UpdatedAtClock(),
      ),
    ),
    snippets,
    SummaryWarnings(summaryLibrarySettings, log),
    tasks,
    log,
  )
  val regexSetRepository = RegexSetRepository(
    library.database,
    library.database.regexSetDao(),
    ChatLookup(library.database.chatDao()),
    UpdatedAtClock(),
    Tombstones(library.database, UpdatedAtClock()),
  )
  private val chatRegexScripts = ChatRegexScripts(regexSetRepository)
  private val regexEngine = ScriptEngine { limits ->
    val generous = 5.seconds
    val session = QuickJsScriptEngine(Dispatchers.Default).open(
      limits.copy(perCall = maxOf(limits.perCall, generous), perTask = maxOf(limits.perTask, 30.seconds)),
    )
    object : ScriptSession by session {
      override suspend fun regex(pattern: String, flags: String, text: String, limit: Duration) =
        session.regex(pattern, flags, text, maxOf(limit, generous))

      override suspend fun regexMatches(pattern: String, flags: String, text: String, limit: Duration) =
        session.regexMatches(pattern, flags, text, maxOf(limit, generous))
    }
  }
  internal val regexRewriter = MessageRegexRewriter(
    engine = regexEngine,
    scripts = chatRegexScripts,
    macroContexts = ChatMacroContexts(
      chats = library.repository,
      characters = library.characters.lookup,
      personas = library.personas.prompts,
      moments = fixedMoments,
      variables = library.variables,
    ),
    log = log,
  ).also { rewriter ->
    library.editTransform = rewriter
    library.receiveTransform = rewriter
  }
  val preparation = ReplyPreparation(
    library.repository,
    library.characters.lookup,
    library.personas.prompts,
    library.presets.repository,
    connections.repository,
    tokenFactors,
    SecretsCheck(connections.vault),
    lorebooks.repository,
    lorebooks.timedStates,
    chatRegexScripts,
    library.characters.tags,
  )
  val generations = GenerationRun(
    requestRun,
    assembly,
    collector,
    replyStream,
    fixedMoments,
    library.contextLogs,
    library.variables,
    snippets,
    live,
  )
  private val starts = GenerationStarts(preparation, taskLauncher)
  private val replyRun = ReplyRun(
    generations,
    library.replyRows,
    live,
    log,
    summaryScheduler,
    library.contextLogs,
  )
  val writer = ReplyWriter(
    library.repository,
    starts,
    library.replyRows,
    LeftoverDraftsAtStart(library.leftoverDrafts, DatabaseOpenedAtStart(library.database, scope), scope),
    replyRun,
    live,
    fixedMoments,
    library.variables,
    summaryScheduler,
    snippets,
    regexRewriter,
  )
  private val impersonationRun = ImpersonationRun(generations, live, library.assemblyWrites, log)
  val impersonations = ImpersonationWriter(starts, impersonationRun, live)
  val removals = MessageRemovals(library.repository, library.messageActions, live, replyRun)

  fun characterDeletes(chats: ChatsWithCharacter = library.characters.chats) =
    CharacterDeletes(library.characters.repository, chats, live, scope, log)

  suspend fun chat(
    mode: String = "normal",
    format: ApiFormat = ApiFormat.OpenAiChatCompletions,
    streaming: Boolean = true,
    key: KeyInput = KeyInput.Entered(TEST_KEY),
    baseUrl: String = stub.host.baseUrl(mode),
    description: String = "",
    headers: List<HeaderDraft> = emptyList(),
    greeting: String = "Hello, {{user}}. I am {{char}}.",
    exampleMessages: String = "",
    fields: (ConnectionFields) -> ConnectionFields = { it },
  ): Chat {
    val connectionId = connected(mode, format, streaming, key, baseUrl, headers, fields)
    val character =
      library.character(firstMessage = greeting, description = description, exampleMessages = exampleMessages)
    return library.started(library.newChat(character).copy(connectionId = connectionId))
  }

  suspend fun chatThatTimesOut(description: String = ""): Chat =
    chat("delay-3000", streaming = false, description = description, fields = { it.copy(timeoutSeconds = 1) })

  suspend fun connected(
    mode: String = "normal",
    format: ApiFormat = ApiFormat.OpenAiChatCompletions,
    streaming: Boolean = true,
    key: KeyInput = KeyInput.Entered(TEST_KEY),
    baseUrl: String = stub.host.baseUrl(mode),
    headers: List<HeaderDraft> = emptyList(),
    fields: (ConnectionFields) -> ConnectionFields = { it },
  ): Uuid {
    val made = draft(name = "Host ${Uuid.random()}", baseUrl = baseUrl, key = key, headers = headers, format = format)
    val fields = fields(made.fields.copy(streaming = streaming))
    return connections.created(made.copy(fields = fields)).id
  }

  suspend fun sent(chatId: Uuid, text: String = "Hello, {{char}}."): Uuid =
    (writer.send(chatId, text) as ReplyStartResult.Started).messageId

  suspend fun arrivedSome(chatId: Uuid) = withTimeout(10.seconds) {
    writer.replies.first { (it[chatId] as? LiveReply.Writing)?.arrived?.text?.isNotEmpty() == true }
  }

  suspend fun settled(chatId: Uuid): LiveReply? = withTimeout(10.seconds) {
    writer.replies.first { it[chatId] !is LiveReply.Writing }[chatId]
  }

  suspend fun impersonated(chatId: Uuid): LiveImpersonation = withTimeout(10.seconds) {
    val settled = impersonations.impersonations.first { it[chatId] != null && it[chatId] !is LiveImpersonation.Writing }
    settled.getValue(chatId)
  }

  suspend fun newestLogId(chatId: Uuid): Uuid = library.contextLogs.logs(chatId).first().first().id

  override fun close() {
    scope.stopBeforeItsDatabaseCloses()
    stub.close()
    library.close()
  }
}
