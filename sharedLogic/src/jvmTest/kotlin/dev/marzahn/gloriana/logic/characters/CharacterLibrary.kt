package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.assets.AssetStore
import dev.marzahn.gloriana.logic.assets.AssetWriteLock
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.files.JvmAvatarFiles
import dev.marzahn.gloriana.logic.characters.files.JvmCardReader
import dev.marzahn.gloriana.logic.characters.files.JvmCardWriter
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.chat.storage.CharacterChats
import dev.marzahn.gloriana.logic.chat.storage.ChatRemovals
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.files.MemoryDestination
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.generation.LiveReplies
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.cardLorebookStore
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.personas.PersonaLibrary
import dev.marzahn.gloriana.logic.regexscripts.CardRegexScripts
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScriptRepository
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.LogsOfChats
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.attachmentRows
import dev.marzahn.gloriana.logic.storage.chatSnippetRemoval
import dev.marzahn.gloriana.logic.storage.chatVariableRemoval
import dev.marzahn.gloriana.logic.storage.lorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.regexScriptLinkRemoval
import dev.marzahn.gloriana.logic.storage.renderingStateRemoval
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import kotlinx.coroutines.flow.first
import java.nio.file.Path
import kotlin.test.assertIs
import kotlin.uuid.Uuid

val Character.kept: KeptCardFields get() = assertIs<StoredKeptFields.Readable>(keptFields).fields

class CharacterLibrary(
  val directory: Path,
  transcoder: AvatarTranscoder = AvatarTranscoder { _, _ -> null },
  faults: Faults = Faults.None,
  hold: ImportHold = ImportHold.None,
  val database: GlorianaDatabase = guardedGlorianaDatabase(directory),
  logs: LogsOfChats = LogsOfChats {},
) : AutoCloseable {
  val clock = TestClock(epochMillis = 1_000)
  internal val updatedAt = UpdatedAtClock(clock)
  internal val assets = AssetStore(LibraryDirectory { directory })
  internal val lock = AssetWriteLock()
  private val tombstones = Tombstones(database, updatedAt)
  internal val chats = CharacterChats(
    database.chatReferenceDao(),
    ChatRemovals(
      database,
      database.chatDao(),
      database.chatRemovalDao(),
      database.lorebookLinkRemoval(updatedAt),
      database.chatVariableRemoval(updatedAt),
      database.chatSnippetRemoval(updatedAt),
      database.renderingStateRemoval(updatedAt),
      updatedAt,
      faults,
      logs,
    ),
    updatedAt,
  )
  private val cardLorebooks =
    database.cardLorebookStore(updatedAt, faults, PersonaLibrary(directory, database, faults).lookup)
  val regexScripts = RegexScriptRepository(database, database.regexScriptDao(), updatedAt, tombstones)
  private val cardRegexScripts = CardRegexScripts(regexScripts, UuidV7IdFactory)
  internal val writes = CharacterWrites(
    database,
    UuidV7IdFactory,
    updatedAt,
    tombstones,
    chats,
    database.lorebookLinkRemoval(updatedAt),
    database.regexScriptLinkRemoval(updatedAt),
    faults,
    logs,
    cardLorebooks,
    cardRegexScripts,
  )
  val repository = CharacterRepository(
    dao = database.characterDao(),
    writes = writes,
    reader = JvmCardReader(assets),
    writer = JvmCardWriter(assets, transcoder),
    hold = hold,
    assetLock = lock,
    cardLorebooks = cardLorebooks,
    cardRegexScripts = cardRegexScripts,
  )
  private val lorebookLinks = LorebookLinkSaves(database.attachmentRows(updatedAt))
  val saves = CharacterSaves(writes, JvmAvatarFiles(assets), lock, lorebookLinks)
  val deletes = CharacterDeletes(repository, chats, LiveReplies(), ApplicationScope { throw AssertionError(it) })

  suspend fun importOne(
    file: PickedFile,
    choice: AlreadyInLibraryChoice = AlreadyInLibraryChoice.Copy,
  ): FileImportResult = repository.import(listOf(file), { AlreadyInLibraryAnswer(choice) }).single()

  suspend fun importedCharacter(file: PickedFile): Character {
    val result = importOne(file)
    check(result is FileImportResult.Imported) { "${file.name} did not import: $result" }
    return character(result.id)
  }

  suspend fun character(id: Uuid): Character =
    assertIs<StoredCharacter.Readable>(repository.storedCharacter(id).first()).character

  suspend fun list(): List<CharacterSummary> = repository.characters().first()

  suspend fun export(id: Uuid, format: CardFormat): Pair<ExportResult, ByteArray> {
    val destination = MemoryDestination()
    return repository.export(id, format, destination) to destination.bytes
  }

  suspend fun attachedLorebooks(id: Uuid): List<Lorebook> =
    database.lorebookAttachmentDao().attachedNewestFirst(id).map { attached ->
      checkNotNull(database.lorebookDao().rows(attached.id)).toLorebook()
    }

  fun storedFiles(): Set<String> = directory.resolve("assets").toFile().walkTopDown()
    .filter { it.isFile && it.parentFile.name != "staging" }.map { it.name }.toSet()

  fun stagingFiles(): List<String> =
    directory.resolve("assets").resolve("staging").toFile().listFiles().orEmpty().map { it.name }

  override fun close() = database.close()
}
