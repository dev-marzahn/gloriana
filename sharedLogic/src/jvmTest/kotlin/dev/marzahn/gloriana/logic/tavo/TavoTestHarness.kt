package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.assets.AvatarPicker
import dev.marzahn.gloriana.logic.assets.CacheDirectory
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.files.JvmAvatarFiles
import dev.marzahn.gloriana.logic.chat.ChatImport
import dev.marzahn.gloriana.logic.chat.ChatImportFingerprint
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.storage.ChatWrites
import dev.marzahn.gloriana.logic.importing.KeyedLibrary
import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.personas.PersonaImport
import dev.marzahn.gloriana.logic.personas.personaWrites
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetLinkSaves
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.attachmentRows
import dev.marzahn.gloriana.logic.storage.characterLookup
import dev.marzahn.gloriana.logic.storage.variableRowWrites
import java.nio.file.Files
import java.nio.file.Path

internal val neverAsked = AlreadyInLibraryQuestion { error("asked about ${it.fileName}") }

internal val duplicatesLeftOut = AlreadyInLibraryQuestion {
  AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel, forTheRestOfThePick = true)
}

internal fun characterRow(id: Long, name: String) = TavoCharacterRow(
  id = id,
  name = name,
  personality = "",
  scenario = "",
  firstMessage = "",
  exampleMessages = "",
  avatar = "",
  description = "",
  creatorNotes = "",
  systemPrompt = "",
  postHistoryInstructions = "",
  alternateGreetings = emptyList(),
  tags = emptyList(),
  creator = "",
  characterVersion = "",
  extensionsJson = "",
  nickname = "",
  source = emptyList(),
  groupOnlyGreetings = emptyList(),
  creationDate = null,
  modificationDate = null,
  creatorNotesMultilingualJson = "",
)

internal class TavoTestHarness(
  val directory: Path,
  val cacheDir: Path = Files.createDirectories(directory.resolve("cache")),
) : AutoCloseable {
  val chats = ChatLibrary(directory)
  val lorebooks = LorebookLibrary(chats)
  val opener = JvmTavoBackupOpener()
  val extracts = TavoExtractStore(CacheDirectory { cacheDir })
  val databaseOpener = JvmTavoDatabaseOpener(extracts)

  private val updatedAt = UpdatedAtClock(chats.clock)
  private val linkSaves = LorebookLinkSaves(chats.database.attachmentRows(updatedAt))
  private val personaImport = PersonaImport(
    dao = chats.database.personaDao(),
    writes = chats.database.personaWrites(updatedAt, chats.faults),
    lorebookLinks = linkSaves,
    ids = UuidV7IdFactory,
    avatars = AvatarPicker(JvmAvatarFiles(chats.characters.assets), chats.characters.lock),
  )
  private val chatImport = ChatImport(
    dao = chats.database.chatDao(),
    writes = ChatWrites(
      database = chats.database,
      dao = chats.database.chatDao(),
      variables = chats.database.variableRowWrites(updatedAt),
      ids = UuidV7IdFactory,
      clock = updatedAt,
      faults = chats.faults,
    ),
    lorebookLinks = linkSaves,
    regexSetLinks = RegexSetLinkSaves(chats.database.regexSetDao(), updatedAt),
  )

  fun importer(
    characters: CharacterRepository = chats.characters.repository,
    dbOpener: TavoDatabaseOpener = databaseOpener,
  ): TavoBackupImporter {
    val dbImporter = TavoDatabaseImporter(
      reader = TavoSnapshotReader(),
      characters = TavoCharacters(characters, chats.database.characterLookup(updatedAt)),
      personas = personaImport,
      library = KeyedLibrary(
        lorebooks = lorebooks.repository,
        presets = chats.presets.repository,
        presetImport = chats.presets.import,
        regexSets = chats.characters.regexSets,
      ),
      chatImporter = TavoChatImporter(chats.repository, chatImport),
      ids = UuidV7IdFactory,
    )
    return TavoBackupImporter(opener, dbOpener, characters, dbImporter)
  }

  suspend fun existingChatFingerprints(): Set<ChatImportFingerprint> = chatImport.existingFingerprints()

  override fun close() = chats.close()
}
