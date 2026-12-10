package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.ShippedDefaultsAtStart
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.chat.file.ChatExport
import dev.marzahn.gloriana.logic.chat.file.ChatFileReads
import dev.marzahn.gloriana.logic.chat.fork.ChatFork
import dev.marzahn.gloriana.logic.chat.fork.ChatForkWrites
import dev.marzahn.gloriana.logic.chat.storage.ChatRemovals
import dev.marzahn.gloriana.logic.chat.storage.ChatWrites
import dev.marzahn.gloriana.logic.chat.storage.DraftSettling
import dev.marzahn.gloriana.logic.chat.storage.LeftoverDrafts
import dev.marzahn.gloriana.logic.chat.storage.MessageWrites
import dev.marzahn.gloriana.logic.chat.storage.ReplyRows
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.contextlog.ContextLogsSweptAtStart
import dev.marzahn.gloriana.logic.debug.FaultSwitch
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.personas.PersonaLibrary
import dev.marzahn.gloriana.logic.presets.PresetLibrary
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoments
import dev.marzahn.gloriana.logic.storage.DatabaseOpenedAtStart
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.template.ejs.ejsInTests
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.assemblyWritesCommit
import dev.marzahn.gloriana.logic.storage.chatLorebookFork
import dev.marzahn.gloriana.logic.storage.chatRegexSetFork
import dev.marzahn.gloriana.logic.storage.chatRegexSetRemoval
import dev.marzahn.gloriana.logic.storage.chatRenderingFork
import dev.marzahn.gloriana.logic.storage.chatSnippetFork
import dev.marzahn.gloriana.logic.storage.chatSnippetRemoval
import dev.marzahn.gloriana.logic.storage.chatVariableRemoval
import dev.marzahn.gloriana.logic.storage.lorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.messageSnippetChanges
import dev.marzahn.gloriana.logic.storage.renderingStateRemoval
import dev.marzahn.gloriana.logic.storage.variableRepository
import dev.marzahn.gloriana.logic.storage.variableRowWrites
import dev.marzahn.gloriana.logic.testing.guardedContextLogDatabase
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private val nothingLogged = ProblemLog { message, cause -> throw AssertionError("Logged: $message", cause) }

class ChatLibrary(
  directory: Path,
  val database: GlorianaDatabase = guardedGlorianaDatabase(directory),
  val faults: FaultSwitch = FaultSwitch(),
) : AutoCloseable {
  private val scopeFailures: MutableList<Throwable> = CopyOnWriteArrayList()
  val problems = mutableListOf<String>()
  val contextLogDatabase = guardedContextLogDatabase(directory)
  val contextLogs = ContextLogs(contextLogDatabase, { message, _ -> problems += message }, UuidV7IdFactory)
  val characters = CharacterLibrary(directory, faults = faults, database = database, logs = contextLogs)
  val personas = PersonaLibrary(directory, database, faults)
  val presets = PresetLibrary(directory, database, faults)
  val connections = presets.connections
  val clock = TestClock(epochMillis = 1_000)
  private val updatedAt = UpdatedAtClock(clock)
  private val scope = ApplicationScope { scopeFailures += it }
  private val shippedDefaults = ShippedDefaultsAtStart(
    personas.default,
    presets.default,
    nothingLogged,
    DatabaseOpenedAtStart(database, scope),
    scope,
  )
  val regexErrors = MessageRegexErrors()
  var editTransform: MessageEditTransform = MessageEditTransform.Identity
  var receiveTransform: MessageReceiveTransform = MessageReceiveTransform.Identity
  private val settling = DraftSettling(
    database.chatDao(),
    database.swipeDraftDao(),
    updatedAt,
    faults,
    MessageReceiveTransform { chatId, prefix, added -> receiveTransform.transformReply(chatId, prefix, added) },
    regexErrors,
  )
  internal val leftoverDrafts = LeftoverDrafts(database, database.swipeDraftDao(), settling) { message, _ ->
    problems += message
  }
  internal val assemblyWrites = database.assemblyWritesCommit(updatedAt)
  internal val replyRows = ReplyRows(
    database,
    database.chatDao(),
    database.swipeDraftDao(),
    settling,
    UuidV7IdFactory,
    updatedAt,
    assemblyWrites,
    regexErrors,
  )
  val variables = database.variableRepository(updatedAt)
  val messageActions = MessageActions(
    MessageWrites(
      database,
      database.chatDao(),
      database.messageSnippetChanges(updatedAt),
      database.renderingStateRemoval(updatedAt),
      updatedAt,
      faults,
      MessageEditTransform { chatId, role, depth, text -> editTransform.transform(chatId, role, depth, text) },
      regexErrors,
    ),
  )
  val greetingEjsChecker = GreetingEjsChecker(
    CharacterLookup(database.characterDao()),
    personas.prompts,
    variables,
    fixedMoments,
    ejsInTests,
  )
  internal val chatWrites = ChatWrites(
    database,
    database.chatDao(),
    database.variableRowWrites(updatedAt),
    UuidV7IdFactory,
    updatedAt,
    faults,
  )
  internal val chatOpenings = ChatOpenings(
    CharacterLookup(database.characterDao()),
    personas.prompts,
    presets.lookup,
    connections.lookup,
    variables,
    fixedMoments,
    ejsInTests,
  )
  val repository = ChatRepository(
    database.chatDao(),
    chatWrites,
    ChatRemovals(
      database,
      database.chatDao(),
      database.chatRemovalDao(),
      database.lorebookLinkRemoval(updatedAt),
      database.chatRegexSetRemoval(updatedAt),
      database.chatVariableRemoval(updatedAt),
      database.chatSnippetRemoval(updatedAt),
      database.renderingStateRemoval(updatedAt),
      updatedAt,
      faults,
      contextLogs,
      regexErrors,
    ),
    chatOpenings,
    ChatSettingTargets(personas.lookup, presets.lookup, connections.lookup),
    shippedDefaults,
  )
  val export = ChatExport(
    ChatFileReads(database, database.chatDao(), CharacterLookup(database.characterDao()), personas.prompts, faults),
  )
  val fork = ChatFork(
    ChatForkWrites(
      database,
      database.chatDao(),
      database.swipeDraftDao(),
      database.chatSnippetFork(),
      database.chatLorebookFork(),
      database.chatRegexSetFork(),
      database.chatRenderingFork(),
      UuidV7IdFactory,
      updatedAt,
      faults,
    ),
  )

  suspend fun shippedDefaultsWritten() {
    shippedDefaults.written.await()
    checkNotNull(personas.lookup.default().first())
    checkNotNull(presets.lookup.default().first())
  }

  suspend fun character(
    name: String = "Ada",
    firstMessage: String = "Hello, {{user}}. I am {{char}}.",
    alternateGreetings: List<String> = emptyList(),
    description: String = "",
    exampleMessages: String = "",
  ): Character = characters.importedCharacter(
    CorpusFile(
      "$name.json",
      Json.encodeToString(
        buildJsonObject {
          put("spec", "chara_card_v2")
          put("spec_version", "2.0")
          put(
            "data",
            buildJsonObject {
              put("name", name)
              put("first_mes", firstMessage)
              put("description", description)
              put("mes_example", exampleMessages)
              put("alternate_greetings", JsonArray(alternateGreetings.map(::JsonPrimitive)))
            },
          )
        },
      ).toByteArray(),
    ),
  )

  suspend fun newChat(character: Character): NewChat {
    shippedDefaultsWritten()
    val defaults = repository.newChatDefaults()
    return NewChat(
      characterId = character.id,
      personaId = checkNotNull(defaults.personaId),
      presetId = checkNotNull(defaults.presetId),
      connectionId = defaults.connectionId,
    )
  }

  suspend fun makeUnreadable(characterId: Uuid) {
    val dao = database.characterDao()
    dao.update(checkNotNull(dao.rows(characterId)).character.copy(avatarHash = "not a hash"))
  }

  suspend fun started(chat: NewChat): Chat =
    stored(assertIs<StartChatResult.Started>(repository.start(chat)).chatId)

  suspend fun renamed(chatId: Uuid, typed: String): ChatRenameResult =
    repository.rename(chatId, assertIs<ChatTitleCheck.Valid>(ChatTitle.check(typed)).title)

  suspend fun stored(id: Uuid): Chat = checkNotNull(repository.chat(id).first())

  suspend fun messages(chatId: Uuid): List<ChatMessage> = repository.messages(chatId).first()

  suspend fun sweepContextLogsAtStart() =
    ContextLogsSweptAtStart(contextLogs, repository, DatabaseOpenedAtStart(database, scope), scope).swept.await()

  override fun close() {
    scope.stopBeforeItsDatabaseCloses()
    database.close()
    contextLogDatabase.close()
    assertEquals(emptyList(), scopeFailures.toList(), "Application work failed")
  }
}
