package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.assets.AvatarPicker
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CardFixtures
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.files.JvmAvatarFiles
import dev.marzahn.gloriana.logic.characters.files.JvmCardReader
import dev.marzahn.gloriana.logic.chat.ChatImport
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.chat.NewChatDefaults
import dev.marzahn.gloriana.logic.chat.storage.ChatWrites
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.lorebook.AttachTargets
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.storage.AttachmentWrites
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.personas.PersonaImport
import dev.marzahn.gloriana.logic.personas.PersonaLibrary
import dev.marzahn.gloriana.logic.personas.storage.PersonaWrites
import dev.marzahn.gloriana.logic.presets.PresetLibrary
import dev.marzahn.gloriana.logic.presets.file.PresetJsonReader
import dev.marzahn.gloriana.logic.regexscripts.import.JvmRegexZipReader
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetLinkSaves
import dev.marzahn.gloriana.logic.sillytavern.SillyTavernDirectoryImporter
import dev.marzahn.gloriana.logic.sillytavern.SillyTavernStores
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.attachmentRows
import dev.marzahn.gloriana.logic.storage.lorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.tagLinkStore
import dev.marzahn.gloriana.logic.storage.variableRowWrites
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.logic.tasks.KeepAliveLosses
import dev.marzahn.gloriana.logic.tasks.TaskHold
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import java.nio.file.Files
import java.nio.file.Path

internal class BulkImportHarness(
  val directory: Path,
  faults: Faults = Faults.None,
  workerCount: Int = 4,
  batchSize: Int = BULK_BATCH_SIZE,
) : AutoCloseable {
  val characters = CharacterLibrary(directory, faults = faults)
  val database = characters.database
  private val appScope = ApplicationScope(Dispatchers.Default) {}
  val keepAlive = ControllableKeepAlive()
  val runner = TaskRunner(appScope, keepAlive)
  private val problemLog = ProblemLog { message, cause -> characters.problems += message to cause }

  private val tagLinks = database.tagLinkStore(characters.updatedAt)
  private val personas = PersonaLibrary(directory, database, faults)
  private val lorebookTargets = AttachTargets(
    CharacterLookup(database.characterDao(), tagLinks),
    personas.lookup,
    ChatLookup(database.chatDao()),
  )
  private val lorebookAttachments = AttachmentWrites(
    database,
    database.attachmentRows(characters.updatedAt),
    lorebookTargets,
  )
  val lorebooks = LorebookRepository(
    database = database,
    dao = database.lorebookDao(),
    attachments = database.lorebookAttachmentDao(),
    writes = LorebookWrites(
      database,
      database.lorebookDao(),
      database.lorebookAttachmentDao(),
      database.lorebookTimedStateDao(),
      characters.updatedAt,
      faults,
      tagLinks,
    ),
    attachmentWrites = lorebookAttachments,
    targets = lorebookTargets,
  )

  private val presetLibrary = PresetLibrary(directory, database, faults)
  val presets = presetLibrary.repository
  val presetImport = presetLibrary.import
  val regexSets = characters.regexSets
  val characterLookup = CharacterLookup(database.characterDao(), tagLinks)
  private val cardReader = JvmCardReader(characters.assets, problemLog)
  private val presetReader = PresetJsonReader(UuidV7IdFactory)
  private val tombstones = Tombstones(database, characters.updatedAt)
  private val linkSaves = LorebookLinkSaves(database.attachmentRows(characters.updatedAt))
  private val personaImport = PersonaImport(
    dao = database.personaDao(),
    writes = PersonaWrites(
      database = database,
      dao = database.personaDao(),
      ids = UuidV7IdFactory,
      clock = characters.updatedAt,
      tombstones = tombstones,
      faults = faults,
      lorebooks = database.lorebookLinkRemoval(characters.updatedAt),
      tags = tagLinks,
    ),
    lorebookLinks = linkSaves,
    ids = UuidV7IdFactory,
    avatars = AvatarPicker(JvmAvatarFiles(characters.assets), characters.lock),
  )
  private val chatImport = ChatImport(
    dao = database.chatDao(),
    writes = ChatWrites(
      database = database,
      dao = database.chatDao(),
      variables = database.variableRowWrites(characters.updatedAt),
      ids = UuidV7IdFactory,
      clock = characters.updatedAt,
      faults = faults,
    ),
    lorebookLinks = linkSaves,
    regexSetLinks = RegexSetLinkSaves(database.regexSetDao(), characters.updatedAt),
  )
  val tags = TagRepository(
    dao = database.tagDao(),
    writes = characters.tagWrites,
  )
  private val sillyTavernImporter = SillyTavernDirectoryImporter(
    SillyTavernStores(
      cardReader = cardReader,
      characters = characters.repository,
      characterLookup = characterLookup,
      personas = personaImport,
      lorebooks = lorebooks,
      presets = presets,
      presetImport = presetImport,
      presetReader = presetReader,
      regexSets = regexSets,
      chatDefaults = { NewChatDefaults(personaId = null, presetId = null, connectionId = null) },
      chatImport = chatImport,
      ids = UuidV7IdFactory,
    ),
  )

  val importer = BulkImporter(
    zipOpener = JvmBulkZipOpener(),
    classifier = BulkFileClassifier(
      cardReader = cardReader,
      regexZipReader = JvmRegexZipReader(),
      presetReader = presetReader,
      ids = UuidV7IdFactory,
    ),
    stores = BulkWriterStores(
      database = database,
      characters = characters.repository,
      lorebooks = lorebooks,
      presets = presets,
      presetImport = presetImport,
      regexSets = regexSets,
      ids = UuidV7IdFactory,
      faults = faults,
    ),
    sillyTavernImporter = sillyTavernImporter,
    assetLock = characters.lock,
    workerCount = workerCount,
    batchSize = batchSize,
  )

  val bulkImports = BulkImports(importer, runner, problemLog)

  override fun close() {
    appScope.cancel()
    characters.close()
  }
}

internal class ControllableKeepAlive : KeepAlive {
  var losses: KeepAliveLosses? = null
    private set

  override suspend fun start(shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses) {
    this.losses = losses
  }

  override fun stop() = Unit

  override fun holdWhileRunning(): TaskHold = TaskHold {}
}

internal fun alwaysAnswer(
  choice: AlreadyInLibraryChoice,
  forTheRest: Boolean = false,
): AlreadyInLibraryQuestion = AlreadyInLibraryQuestion {
  AlreadyInLibraryAnswer(choice, forTheRest)
}

internal fun writeFolder(root: Path, name: String, files: Map<String, ByteArray>): PickedFolder {
  val dir = root.resolve(name)
  Files.createDirectories(dir)
  for ((relative, bytes) in files) {
    val target = dir.resolve(relative)
    Files.createDirectories(target.parent)
    Files.write(target, bytes)
  }
  return DesktopPickedFolder(dir)
}

internal fun writeZipFile(root: Path, name: String, files: Map<String, ByteArray>): PickedFile {
  val path = root.resolve(name)
  Files.createDirectories(path.parent)
  val entries = files.entries.map { (k, v) -> k to v }.toTypedArray()
  Files.write(path, CardFixtures.zip(*entries))
  return DesktopPickedFile(path)
}

internal object BulkTestFixtures {
  val lorebookJson = """
    {
      "name": "Saltmarsh Almanac",
      "entries": {
        "0": {
          "uid": 0,
          "displayIndex": 0,
          "key": ["harbor", "tide"],
          "comment": "Harbor tides",
          "content": "The tide turns every six bells.",
          "constant": false,
          "disable": false,
          "order": 100
        }
      }
    }
  """.trimIndent().encodeToByteArray()

  val lorebookUpdatedJson = """
    {
      "name": "Saltmarsh Almanac",
      "entries": {
        "0": {
          "uid": 0,
          "displayIndex": 0,
          "key": ["harbor", "storm"],
          "comment": "Storm tides",
          "content": "Storms double the surge.",
          "constant": false,
          "disable": false,
          "order": 100
        }
      }
    }
  """.trimIndent().encodeToByteArray()

  val presetWithSamplersAndProxyJson = """
    {
      "temperature": 0.85,
      "top_p": 0.92,
      "reverse_proxy": "https://proxy.example.invalid/v1",
      "proxy_password": "secret-proxy-password",
      "prompts": [
        {
          "identifier": "main",
          "name": "Main Prompt",
          "role": "system",
          "content": "Write vividly."
        }
      ],
      "prompt_order": [
        {
          "character_id": 100001,
          "order": [
            { "identifier": "main", "enabled": true }
          ]
        }
      ]
    }
  """.trimIndent().encodeToByteArray()

  val presetModifiedJson = """
    {
      "temperature": 0.7,
      "prompts": [
        {
          "identifier": "main",
          "name": "Main Prompt",
          "role": "system",
          "content": "Write concisely."
        }
      ],
      "prompt_order": [
        {
          "character_id": 100001,
          "order": [
            { "identifier": "main", "enabled": true }
          ]
        }
      ]
    }
  """.trimIndent().encodeToByteArray()

  val regexFirstJson = """
    {
      "id": "bulk-regex-1",
      "scriptName": "Strip stage whispers",
      "findRegex": "/\\(\\((.*?)\\)\\)/g",
      "replaceString": "($1)",
      "trimStrings": [],
      "placement": [2],
      "disabled": false,
      "markdownOnly": true,
      "promptOnly": false,
      "runOnEdit": false,
      "substituteRegex": 0,
      "minDepth": null,
      "maxDepth": null
    }
  """.trimIndent().encodeToByteArray()

  val regexSecondJson = """
    {
      "id": "bulk-regex-2",
      "scriptName": "Normalize ellipses",
      "findRegex": "/\\.\\.\\./g",
      "replaceString": "…",
      "trimStrings": [],
      "placement": [2],
      "disabled": false,
      "markdownOnly": true,
      "promptOnly": false,
      "runOnEdit": false,
      "substituteRegex": 0,
      "minDepth": null,
      "maxDepth": null
    }
  """.trimIndent().encodeToByteArray()

  val tavoThemeJson = """
    {
      "tavoThemeVersion": 1,
      "themeName": "Coastal Dusk",
      "accentHex": "#336699"
    }
  """.trimIndent().encodeToByteArray()

  val regexZipBytes = CardFixtures.zip(
    "01-first.json" to regexFirstJson,
    "02-second.json" to regexSecondJson,
  )
}
