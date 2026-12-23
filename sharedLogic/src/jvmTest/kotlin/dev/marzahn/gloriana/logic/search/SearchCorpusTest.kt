package dev.marzahn.gloriana.logic.search

import androidx.paging.testing.asSnapshot
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.characters.CharacterNote
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.storage.CharacterEntity
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.chat.storage.ChatCharacterEntity
import dev.marzahn.gloriana.logic.chat.storage.ChatEntity
import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.fixtures.ExpectedSearchQuery
import dev.marzahn.gloriana.logic.fixtures.ImportSearchFixtures
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentEntity
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookEntity
import dev.marzahn.gloriana.logic.personas.PersonaSearch
import dev.marzahn.gloriana.logic.personas.storage.PersonaEntity
import dev.marzahn.gloriana.logic.presets.storage.PresetEntity
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.buildGlorianaDatabase
import dev.marzahn.gloriana.logic.storage.libraryItemTables
import dev.marzahn.gloriana.logic.summary.storage.SnippetEntity
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.storage.TagWrites
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class SearchCorpusTest {
  @TempDir
  lateinit var tempDir: Path

  @Test
  fun everyExpectedQueryInSearchCorpusReturnsExpectedResults() = runTest {
    val env = seedCorpus(tempDir.resolve("corpus.db"))
    try {
      for (expected in env.manifest.expectedQueries) {
        val actual = env.runExpected(expected)
        assertEquals(expected.expectedNames, actual, "Query ${expected.id} (${expected.kind})")
      }
    } finally {
      env.database.close()
    }
  }

  @Test
  fun multipleWithAndWithoutTagsAndNestedFoldersFilterAccurately() = runTest {
    val env = seedCorpus(tempDir.resolve("filters.db"))
    try {
      val aviation = env.tagId("aviation")
      val expedition = env.tagId("expedition")
      val harbor = env.tagId("harbor")
      val maritime = env.tagId("maritime")

      val bothTags = env.librarySearch.characters(
        CharacterSearchQuery(
          includeTagIds = setOf(aviation, expedition),
          sort = CharacterSort.Name,
        ),
      ).asSnapshot()
      assertEquals(listOf("Kestrel Vance"), bothTags.map { it.name })

      val expeditionWithoutHarbor = env.librarySearch.characters(
        CharacterSearchQuery(
          includeTagIds = setOf(expedition),
          excludeTagIds = setOf(harbor),
          sort = CharacterSort.Name,
        ),
      ).asSnapshot()
      assertEquals(listOf("Maren Solberg"), expeditionWithoutHarbor.map { it.name })

      val expeditionWithoutBoth = env.librarySearch.characters(
        CharacterSearchQuery(
          includeTagIds = setOf(expedition),
          excludeTagIds = setOf(harbor, maritime),
          sort = CharacterSort.Name,
        ),
      ).asSnapshot()
      assertEquals(emptyList(), expeditionWithoutBoth.map { it.name })

      val deepFolder = assertIs<FolderCreateResult.Created>(
        env.folders.create(
          LibraryItemKind.Character,
          "Deep",
          parentId = env.folderId(LibraryItemKind.Character, "Stories/Fantasy"),
        ),
      ).folder
      val kestrelId = env.characterIds.getValue("Kestrel Vance")
      env.folders.moveItem(LibraryItemKind.Character, kestrelId, deepFolder.id)

      val inStories = env.librarySearch.characters(
        CharacterSearchQuery(
          folderId = env.folderId(LibraryItemKind.Character, "Stories"),
          sort = CharacterSort.Name,
        ),
      ).asSnapshot()
      assertTrue("Kestrel Vance" in inStories.map { it.name })
      assertEquals(7, env.librarySearch.characterCount(
        CharacterSearchQuery(folderId = env.folderId(LibraryItemKind.Character, "Stories")),
      ).first())
    } finally {
      env.database.close()
    }
  }

  @Test
  fun pagingLoadsMultiplePagesAndWildcardCharactersInCjkQueriesAreEscaped() = runTest {
    val env = seedCorpus(tempDir.resolve("paging.db"))
    try {
      val allCharactersCount = env.librarySearch.characterCount(CharacterSearchQuery()).first()
      assertEquals(env.manifest.counts.totalCharacters, allCharactersCount)

      val paged = env.librarySearch.characters(
        CharacterSearchQuery(sort = CharacterSort.Name),
        pageSize = 25,
      ).asSnapshot {
        scrollTo(60)
      }
      assertTrue(paged.size >= 60)

      val wildcardCjk = env.librarySearch.characters(
        CharacterSearchQuery(text = "灯台%"),
      ).asSnapshot()
      assertEquals(emptyList(), wildcardCjk)

      val cjkWithPunctuationToken = env.librarySearch.characters(
        CharacterSearchQuery(text = "島蓮 -"),
      ).asSnapshot()
      assertEquals(listOf("月島蓮"), cjkWithPunctuationToken.map { it.name })

      val punctuationOnly = env.librarySearch.characters(
        CharacterSearchQuery(text = "---"),
      ).asSnapshot()
      assertEquals(emptyList(), punctuationOnly)

      val operatorBetweenWords = env.librarySearch.characters(
        CharacterSearchQuery(text = "Kestrel - Vance"),
      ).asSnapshot()
      assertEquals(listOf("Kestrel Vance"), operatorBetweenWords.map { it.name })

      val prefixWithOperator = env.librarySearch.characters(
        CharacterSearchQuery(text = "Orin - Bellw"),
      ).asSnapshot()
      assertEquals(listOf("Orin Bellweather"), prefixWithOperator.map { it.name })

      val diacriticWithOperator = env.librarySearch.characters(
        CharacterSearchQuery(text = "Elodie &"),
      ).asSnapshot()
      assertEquals(listOf("Élodie Marais"), diacriticWithOperator.map { it.name })

      val accentedWithOperator = env.librarySearch.characters(
        CharacterSearchQuery(text = "Élodie &"),
      ).asSnapshot()
      assertEquals(listOf("Élodie Marais"), accentedWithOperator.map { it.name })
    } finally {
      env.database.close()
    }
  }

  @Test
  fun chatsSearchExposesMatchMetadataExcludesCoveredSnippetsAndPreservesActiveOrder() = runTest {
    val env = seedCorpus(tempDir.resolve("chats.db"))
    try {
      val summaryHits = env.chatSearch.chats(ChatSearchQuery(text = "zephyrbridge")).first()
      assertEquals(listOf("Monsoon Crossing at Dawn"), summaryHits.map { it.chat.title })
      assertNull(summaryHits.single().matchedCharacterName)
      assertNotNull(summaryHits.single().matchedSummaryText)
      assertTrue("zephyrbridge" in summaryHits.single().matchedSummaryText.orEmpty())

      val characterHits = env.chatSearch.chats(ChatSearchQuery(text = "Solberg")).first()
      assertEquals(listOf("Deep Kelp Trench", "Harbor Soundings"), characterHits.map { it.chat.title })
      assertEquals("Maren Solberg", characterHits.first().matchedCharacterName)
      assertNull(characterHits.first().matchedSummaryText)

      val filteredByKestrel = env.chatSearch.chats(
        ChatSearchQuery(characterId = env.characterIds.getValue("Kestrel Vance")),
      ).first()
      assertEquals(
        listOf("Quiet Deck Watch", "Rigging the Aft Sail", "Monsoon Crossing at Dawn"),
        filteredByKestrel.map { it.chat.title },
      )

      val chatId = filteredByKestrel.first().chat.id
      val coverId = UuidV7IdFactory.newId()
      env.database.snippetDao().insert(
        SnippetEntity(
          id = UuidV7IdFactory.newId(),
          chatId = chatId,
          layer = 0,
          position = 0,
          text = "coveredonlytoken should not match",
          staleMark = null,
          edited = false,
          firstPosition = 0,
          lastPosition = 1,
          coveredBy = coverId,
          updatedAt = 9_999,
        ),
      )
      assertEquals(
        emptyList(),
        env.chatSearch.chats(ChatSearchQuery(text = "coveredonlytoken")).first(),
      )
    } finally {
      env.database.close()
    }
  }

  @Test
  fun personaAndLorebookSortsWorkIncludingLastChattedAndGlobalLorebook() = runTest {
    val env = seedCorpus(tempDir.resolve("sorts.db"))
    try {
      val personasByOrder = env.personaSearch.personas(
        PersonaSearchQuery(
          folderId = env.folderId(LibraryItemKind.Persona, "Stories/Maritime"),
          sort = PersonaSort.YourOrder,
        ),
      ).asSnapshot()
      assertEquals(listOf("Avery Lind", "蒼井湊"), personasByOrder.map { it.fields.name })

      val personasByName = env.personaSearch.personas(
        PersonaSearchQuery(
          folderId = env.folderId(LibraryItemKind.Persona, "Stories"),
          sort = PersonaSort.Name,
        ),
      ).asSnapshot()
      assertEquals(listOf("Avery Lind", "Nadia Okafor", "蒼井湊"), personasByName.map { it.fields.name })

      val globalBookId = UuidV7IdFactory.newId()
      env.database.lorebookDao().insert(
        LorebookEntity(
          id = globalBookId,
          name = "Zeta Global Book",
          global = true,
          extra = JsonObject(emptyMap()),
          createdAt = 1L,
          updatedAt = 1L,
          folderId = env.folderId(LibraryItemKind.Lorebook, "Stories/Maritime"),
          favourite = false,
          tagsText = "",
        ),
      )
      val booksByLastChatted = env.librarySearch.lorebooks(
        LorebookSearchQuery(
          folderId = env.folderId(LibraryItemKind.Lorebook, "Stories/Maritime"),
          sort = LorebookSort.LastChatted,
        ),
      ).asSnapshot()
      assertEquals("Zeta Global Book", booksByLastChatted.first().name)
    } finally {
      env.database.close()
    }
  }

  @Test
  fun nameSortFoldsAccentsAndCaseWithoutIcuAcrossAllKinds() = runTest {
    val database = androidx.room.Room.databaseBuilder<GlorianaDatabase>(
      name = tempDir.resolve("name-sort.db").toString(),
    ).buildGlorianaDatabase()
    try {
      val search = LibrarySearch(database, database.searchDao())
      val personaSearch = PersonaSearch(search, database.personaDao())
      listOf("Zed", "eve", "Éva").forEachIndexed { index, name ->
        insertNamedItems(database, name, (index + 1).toLong())
      }

      val expectedOrder = listOf("Éva", "eve", "Zed")
      assertEquals(
        expectedOrder,
        search.characters(CharacterSearchQuery(sort = CharacterSort.Name)).asSnapshot().map { it.name },
      )
      assertEquals(
        expectedOrder,
        personaSearch.personas(PersonaSearchQuery(sort = PersonaSort.Name)).asSnapshot().map { it.fields.name },
      )
      assertEquals(
        expectedOrder,
        search.lorebooks(LorebookSearchQuery(sort = LorebookSort.Name)).asSnapshot().map { it.name },
      )
    } finally {
      database.close()
    }
  }

  private suspend fun insertNamedItems(database: GlorianaDatabase, name: String, ts: Long) {
    database.characterDao().insert(
      CharacterEntity(
        id = UuidV7IdFactory.newId(),
        name = name,
        nickname = "",
        description = "",
        personality = "",
        scenario = "",
        firstMessage = "",
        exampleMessages = "",
        creator = "",
        characterVersion = "1.0",
        creatorNotes = "",
        systemPrompt = "",
        postHistoryInstructions = "",
        characterNote = CharacterNote("", 4, PromptRole.System),
        pronouns = Pronouns(),
        avatarHash = null,
        keptFields = "{}",
        cardJson = "{}",
        nameKey = name,
        creatorKey = "",
        importedAt = ts,
        updatedAt = ts,
        cardLorebookNone = false,
      ),
    )
    database.personaDao().insert(
      PersonaEntity(
        id = UuidV7IdFactory.newId(),
        name = name,
        description = "",
        personaLabel = "",
        personaNote = "",
        pronouns = Pronouns(),
        avatarHash = null,
        position = ts,
        updatedAt = ts,
      ),
    )
    database.lorebookDao().insert(
      LorebookEntity(
        id = UuidV7IdFactory.newId(),
        name = name,
        global = false,
        extra = JsonObject(emptyMap()),
        createdAt = ts,
        updatedAt = ts,
      ),
    )
  }

  private suspend fun seedCorpus(dbPath: Path): CorpusEnv {
    val database = androidx.room.Room.databaseBuilder<GlorianaDatabase>(name = dbPath.toString())
      .buildGlorianaDatabase()
    val manifest = ImportSearchFixtures.searchCorpusManifest()
    val clock = UpdatedAtClock(TestClock(epochMillis = 1_762_000_000_000L))
    val tables = database.libraryItemTables()
    val tombstones = Tombstones(database, clock)
    val tagWrites = TagWrites(database, database.tagDao(), tables, UuidV7IdFactory, clock, tombstones)
    val tags = TagRepository(database.tagDao(), tagWrites)
    val folders = FolderRepository(database, database.folderDao(), tables, UuidV7IdFactory, clock, tombstones)
    val favourites = FavouriteRepository(database, tables, clock)

    val folderIds = seedFolders(folders, manifest)
    val characterIds = seedCharacters(database, tags, manifest, folderIds)
    val personaIds = seedPersonas(database, tags, manifest, folderIds)
    seedLorebooks(database, tags, manifest, folderIds)
    seedChats(database, characterIds, personaIds.values.first())

    val librarySearch = LibrarySearch(database, database.searchDao())
    return CorpusEnv(
      database = database,
      manifest = manifest,
      librarySearch = librarySearch,
      personaSearch = PersonaSearch(librarySearch, database.personaDao()),
      chatSearch = ChatSearch(database, database.searchDao()),
      tags = tags,
      folders = folders,
      favourites = favourites,
      folderIds = folderIds,
      characterIds = characterIds,
    )
  }

  private suspend fun seedFolders(
    folders: FolderRepository,
    manifest: dev.marzahn.gloriana.logic.fixtures.SearchCorpusManifest,
  ): Map<Pair<LibraryItemKind, String>, Uuid> {
    val folderIds = mutableMapOf<Pair<LibraryItemKind, String>, Uuid>()
    for (kind in listOf(LibraryItemKind.Character, LibraryItemKind.Persona, LibraryItemKind.Lorebook)) {
      for (folderSpec in manifest.folders) {
        val parentId = folderSpec.parent?.let { folderIds.getValue(kind to it) }
        val leafName = folderSpec.path.substringAfterLast('/')
        val created = assertIs<FolderCreateResult.Created>(folders.create(kind, leafName, parentId))
        folderIds[kind to folderSpec.path] = created.folder.id
      }
    }
    return folderIds
  }

  private suspend fun seedCharacters(
    database: GlorianaDatabase,
    tags: TagRepository,
    manifest: dev.marzahn.gloriana.logic.fixtures.SearchCorpusManifest,
    folderIds: Map<Pair<LibraryItemKind, String>, Uuid>,
  ): Map<String, Uuid> {
    val cards = ImportSearchFixtures.searchCorpusCards()
    val spotlightByName = manifest.spotlightCharacters.associateBy { it.name }
    val characterIds = mutableMapOf<String, Uuid>()
    var fillerIndex = 0
    database.useWriterConnection { transaction ->
      transaction.immediateTransaction {
        for (card in cards) {
          val id = UuidV7IdFactory.newId()
          characterIds[card.name] = id
          val spotlight = spotlightByName[card.name]
          val importedAt = if (spotlight != null) {
            10_000L + spotlight.addedOrder.toLong()
          } else {
            fillerIndex += 1
            fillerIndex.toLong()
          }
          insertCorpusCharacter(database, id, card, spotlight, folderIds, importedAt)
        }
      }
    }
    for (card in cards) {
      if (card.tags.isNotEmpty()) {
        tags.replaceTagNames(LibraryItemKind.Character, characterIds.getValue(card.name), card.tags)
      }
    }
    return characterIds
  }

  private suspend fun insertCorpusCharacter(
    database: GlorianaDatabase,
    id: Uuid,
    card: dev.marzahn.gloriana.logic.fixtures.GeneratedCardEntry,
    spotlight: dev.marzahn.gloriana.logic.fixtures.SpotlightCharacterSpec?,
    folderIds: Map<Pair<LibraryItemKind, String>, Uuid>,
    importedAt: Long,
  ) {
    val folderId = spotlight?.folder?.let { folderIds.getValue(LibraryItemKind.Character to it) }
    database.characterDao().insert(
      CharacterEntity(
        id = id,
        name = card.name,
        nickname = "",
        description = card.description,
        personality = "",
        scenario = "",
        firstMessage = "",
        exampleMessages = "",
        creator = card.creator,
        characterVersion = "1.0",
        creatorNotes = card.creatorNotes,
        systemPrompt = "",
        postHistoryInstructions = "",
        characterNote = CharacterNote("", 4, PromptRole.System),
        pronouns = Pronouns(),
        avatarHash = null,
        keptFields = "{}",
        cardJson = "{}",
        nameKey = card.name.trim(),
        creatorKey = card.creator.trim(),
        importedAt = importedAt,
        updatedAt = importedAt,
        cardLorebookNone = false,
        folderId = folderId,
        favourite = spotlight?.favourite ?: false,
        tagsText = "",
      ),
    )
    if (card.hasEmbeddedLorebook) {
      val bookId = UuidV7IdFactory.newId()
      database.lorebookDao().insert(
        LorebookEntity(
          id = bookId,
          name = card.embeddedLorebookName.orEmpty(),
          global = false,
          extra = JsonObject(emptyMap()),
          createdAt = importedAt,
          updatedAt = importedAt,
        ),
      )
      database.lorebookAttachmentDao().insert(
        LorebookAttachmentEntity(
          lorebookId = bookId,
          targetKind = "character",
          targetId = id,
          broughtByFile = true,
          pickedForCard = false,
          attachedAt = importedAt,
          updatedAt = importedAt,
        ),
      )
    }
  }

  private suspend fun seedPersonas(
    database: GlorianaDatabase,
    tags: TagRepository,
    manifest: dev.marzahn.gloriana.logic.fixtures.SearchCorpusManifest,
    folderIds: Map<Pair<LibraryItemKind, String>, Uuid>,
  ): Map<String, Uuid> {
    val personaIds = mutableMapOf<String, Uuid>()
    manifest.personas.forEachIndexed { index, spec ->
      val id = UuidV7IdFactory.newId()
      personaIds[spec.name] = id
      database.personaDao().insert(
        PersonaEntity(
          id = id,
          name = spec.name,
          description = spec.description,
          personaLabel = spec.title,
          personaNote = "",
          pronouns = Pronouns(),
          avatarHash = null,
          position = (index + 1).toLong(),
          updatedAt = (index + 1).toLong(),
          folderId = spec.folder?.let { folderIds.getValue(LibraryItemKind.Persona to it) },
          favourite = spec.favourite,
          tagsText = "",
        ),
      )
      if (spec.tags.isNotEmpty()) {
        tags.replaceTagNames(LibraryItemKind.Persona, id, spec.tags)
      }
    }
    return personaIds
  }

  private suspend fun seedLorebooks(
    database: GlorianaDatabase,
    tags: TagRepository,
    manifest: dev.marzahn.gloriana.logic.fixtures.SearchCorpusManifest,
    folderIds: Map<Pair<LibraryItemKind, String>, Uuid>,
  ) {
    manifest.lorebooks.forEachIndexed { index, spec ->
      val id = UuidV7IdFactory.newId()
      database.lorebookDao().insert(
        LorebookEntity(
          id = id,
          name = spec.name,
          global = false,
          extra = JsonObject(emptyMap()),
          createdAt = (index + 1).toLong(),
          updatedAt = (index + 1).toLong(),
          folderId = spec.folder?.let { folderIds.getValue(LibraryItemKind.Lorebook to it) },
          favourite = spec.favourite,
          tagsText = "",
        ),
      )
      if (spec.tags.isNotEmpty()) {
        tags.replaceTagNames(LibraryItemKind.Lorebook, id, spec.tags)
      }
    }
  }

  private suspend fun seedChats(
    database: GlorianaDatabase,
    characterIds: Map<String, Uuid>,
    defaultPersonaId: Uuid,
  ) {
    val defaultPresetId = UuidV7IdFactory.newId()
    database.presetDao().insert(
      PresetEntity(
        id = defaultPresetId,
        name = "Default",
        position = 0,
        wrappers = "{}",
        sourceJson = "{}",
        updatedAt = 1L,
      ),
    )
    val chats = ImportSearchFixtures.searchCorpusChats()
    database.useWriterConnection { transaction ->
      transaction.immediateTransaction {
        for (chatSpec in chats) {
          insertCorpusChat(
            database = database,
            chatSpec = chatSpec,
            charId = characterIds.getValue(chatSpec.character),
            defaultPersonaId = defaultPersonaId,
            defaultPresetId = defaultPresetId,
          )
        }
      }
    }
  }

  private suspend fun insertCorpusChat(
    database: GlorianaDatabase,
    chatSpec: dev.marzahn.gloriana.logic.fixtures.SearchChatSpec,
    charId: Uuid,
    defaultPersonaId: Uuid,
    defaultPresetId: Uuid,
  ) {
    val chatId = UuidV7IdFactory.newId()
    database.chatDao().insert(
      ChatEntity(
        id = chatId,
        title = chatSpec.title,
        personaId = defaultPersonaId,
        presetId = defaultPresetId,
        connectionId = null,
        updatedAt = chatSpec.lastMessageEpochMs,
      ),
    )
    database.chatDao().insert(
      ChatCharacterEntity(chatId, charId, position = 0, updatedAt = chatSpec.lastMessageEpochMs),
    )
    val msgId = UuidV7IdFactory.newId()
    database.chatDao().insert(
      MessageEntity(
        id = msgId,
        chatId = chatId,
        position = 0,
        role = MessageRole.Character,
        speakingCharacterId = charId,
        hidden = false,
        shownSwipe = 0,
        updatedAt = chatSpec.lastMessageEpochMs,
      ),
    )
    database.chatDao().insert(
      SwipeEntity(
        id = UuidV7IdFactory.newId(),
        messageId = msgId,
        swipeIndex = 0,
        text = "Hello",
        reasoning = "",
        state = SwipeState.Complete,
        failedLogId = null,
        updatedAt = chatSpec.lastMessageEpochMs,
      ),
    )
    if (chatSpec.summary != null) {
      database.snippetDao().insert(
        SnippetEntity(
          id = UuidV7IdFactory.newId(),
          chatId = chatId,
          layer = 0,
          position = 0,
          text = chatSpec.summary,
          staleMark = null,
          edited = false,
          firstPosition = 0,
          lastPosition = 0,
          coveredBy = null,
          updatedAt = chatSpec.lastMessageEpochMs,
        ),
      )
    }
  }

  private class CorpusEnv(
    val database: GlorianaDatabase,
    val manifest: dev.marzahn.gloriana.logic.fixtures.SearchCorpusManifest,
    val librarySearch: LibrarySearch,
    val personaSearch: PersonaSearch,
    val chatSearch: ChatSearch,
    val tags: TagRepository,
    val folders: FolderRepository,
    val favourites: FavouriteRepository,
    private val folderIds: Map<Pair<LibraryItemKind, String>, Uuid>,
    val characterIds: Map<String, Uuid>,
  ) {
    suspend fun tagId(name: String): Uuid =
      tags.tags().first().first { it.name.equals(name, ignoreCase = true) }.id

    fun folderId(kind: LibraryItemKind, path: String): Uuid = folderIds.getValue(kind to path)

    suspend fun runExpected(spec: ExpectedSearchQuery): List<String> = when (spec.kind) {
      "characters" -> {
        val query = toCharacterQuery(spec)
        val names = librarySearch.characters(query, pageSize = 200).asSnapshot().map { it.name }
        if (spec.sort != null) names else names.sorted()
      }
      "personas" -> {
        val query = toPersonaQuery(spec)
        val names = personaSearch.personas(query, pageSize = 200).asSnapshot().map { it.fields.name }
        if (spec.sort != null) names else names.sorted()
      }
      "lorebooks" -> {
        val query = toLorebookQuery(spec)
        val names = librarySearch.lorebooks(query, pageSize = 200).asSnapshot().map { it.name }
        if (spec.sort != null) names else names.sorted()
      }
      "chats" -> {
        val query = ChatSearchQuery(
          text = spec.query,
          characterId = spec.characterName?.let { characterIds.getValue(it) },
        )
        chatSearch.chats(query).first().map { it.chat.title }.sorted()
      }
      else -> error("Unknown expected query kind ${spec.kind}")
    }

    private suspend fun toCharacterQuery(spec: ExpectedSearchQuery): CharacterSearchQuery = CharacterSearchQuery(
      text = spec.query,
      includeTagIds = spec.includeTags.map { tagId(it) }.toSet(),
      excludeTagIds = spec.excludeTags.map { tagId(it) }.toSet(),
      folderId = spec.folderPath?.let { folderId(LibraryItemKind.Character, it) },
      favouritesOnly = spec.favouritesOnly,
      hasLorebook = spec.hasLorebook,
      sort = when (spec.sort) {
        "name", null -> CharacterSort.Name
        "dateAddedDesc" -> CharacterSort.NewestFirst
        "lastChattedDesc" -> CharacterSort.LastChatted
        else -> error("Unknown sort ${spec.sort}")
      },
    )

    private suspend fun toPersonaQuery(spec: ExpectedSearchQuery): PersonaSearchQuery = PersonaSearchQuery(
      text = spec.query,
      includeTagIds = spec.includeTags.map { tagId(it) }.toSet(),
      excludeTagIds = spec.excludeTags.map { tagId(it) }.toSet(),
      folderId = spec.folderPath?.let { folderId(LibraryItemKind.Persona, it) },
      favouritesOnly = spec.favouritesOnly,
      hasLorebook = spec.hasLorebook,
      sort = when (spec.sort) {
        "name", null -> PersonaSort.Name
        "dateAddedDesc" -> PersonaSort.NewestFirst
        "lastChattedDesc" -> PersonaSort.LastChatted
        else -> error("Unknown sort ${spec.sort}")
      },
    )

    private suspend fun toLorebookQuery(spec: ExpectedSearchQuery): LorebookSearchQuery = LorebookSearchQuery(
      text = spec.query,
      includeTagIds = spec.includeTags.map { tagId(it) }.toSet(),
      excludeTagIds = spec.excludeTags.map { tagId(it) }.toSet(),
      folderId = spec.folderPath?.let { folderId(LibraryItemKind.Lorebook, it) },
      favouritesOnly = spec.favouritesOnly,
      sort = when (spec.sort) {
        "name", null -> LorebookSort.Name
        "dateAddedDesc" -> LorebookSort.NewestFirst
        "lastChattedDesc" -> LorebookSort.LastChatted
        else -> error("Unknown sort ${spec.sort}")
      },
    )
  }
}
