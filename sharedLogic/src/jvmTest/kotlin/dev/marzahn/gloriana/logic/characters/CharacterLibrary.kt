package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.assets.AssetStore
import dev.marzahn.gloriana.logic.assets.AssetWriteLock
import dev.marzahn.gloriana.logic.assets.AvatarPicker
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.files.JvmAvatarFiles
import dev.marzahn.gloriana.logic.characters.files.JvmCardReader
import dev.marzahn.gloriana.logic.characters.files.JvmCardWriter
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.chat.MessageRegexErrors
import dev.marzahn.gloriana.logic.chat.storage.CharacterChats
import dev.marzahn.gloriana.logic.chat.storage.ChatRemovals
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.files.MemoryDestination
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.generation.LiveReplies
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.cardLorebookStore
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.personas.PersonaLibrary
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.LogsOfChats
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.attachmentRows
import dev.marzahn.gloriana.logic.storage.chatRegexSetRemoval
import dev.marzahn.gloriana.logic.storage.chatSnippetRemoval
import dev.marzahn.gloriana.logic.storage.chatVariableRemoval
import dev.marzahn.gloriana.logic.storage.libraryItemTables
import dev.marzahn.gloriana.logic.storage.lorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.renderingStateRemoval
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.storage.TagWrites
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
  val problems = mutableListOf<Pair<String, Throwable>>()
  private val problemLog = ProblemLog { message, cause -> problems += message to cause }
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
      database.chatRegexSetRemoval(updatedAt),
      database.chatVariableRemoval(updatedAt),
      database.chatSnippetRemoval(updatedAt),
      database.renderingStateRemoval(updatedAt),
      updatedAt,
      faults,
      logs,
      MessageRegexErrors(),
    ),
    updatedAt,
  )
  private val cardLorebooks =
    database.cardLorebookStore(updatedAt, faults, PersonaLibrary(directory, database, faults).lookup)
  val regexSets =
    RegexSetRepository(database, database.regexSetDao(), ChatLookup(database.chatDao()), updatedAt, tombstones)
  private val itemTables = database.libraryItemTables()
  internal val tagWrites = TagWrites(database, database.tagDao(), itemTables, UuidV7IdFactory, updatedAt, tombstones)
  val tags = TagRepository(database.tagDao(), tagWrites)
  val folders = FolderRepository(database, database.folderDao(), itemTables, UuidV7IdFactory, updatedAt, tombstones)
  val favourites = FavouriteRepository(database, itemTables, updatedAt)
  internal val writes = CharacterWrites(
    database,
    database.characterChildDao(),
    UuidV7IdFactory,
    updatedAt,
    tombstones,
    chats,
    database.lorebookLinkRemoval(updatedAt),
    faults,
    logs,
    cardLorebooks,
    tagWrites,
  )
  val repository = CharacterRepository(
    dao = database.characterDao(),
    writes = writes,
    reader = JvmCardReader(assets, problemLog),
    writer = JvmCardWriter(assets, transcoder),
    hold = hold,
    assetLock = lock,
    cardLorebooks = cardLorebooks,
    tags = tagWrites,
    problemLog = problemLog,
  )
  private val lorebookLinks = LorebookLinkSaves(database.attachmentRows(updatedAt))
  val saves = CharacterSaves(writes, AvatarPicker(JvmAvatarFiles(assets), lock), lorebookLinks)
  val lookup = CharacterLookup(database.characterDao(), tagWrites)
  val deletes =
    CharacterDeletes(repository, chats, LiveReplies(), ApplicationScope { throw AssertionError(it) }, problemLog)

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
