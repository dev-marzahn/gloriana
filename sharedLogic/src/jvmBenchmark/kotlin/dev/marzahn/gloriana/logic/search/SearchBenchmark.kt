package dev.marzahn.gloriana.logic.search

import androidx.room.Room
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.search.storage.SearchDao
import dev.marzahn.gloriana.logic.search.storage.toSearchPlan
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.buildGlorianaDatabase
import dev.marzahn.gloriana.logic.storage.nameSortKey
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Measurement
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.benchmark.Warmup
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.uuid.Uuid

private const val BENCHMARK_CHARACTER_COUNT = 10_000
private const val CJK_INTERVAL = 40
private const val LOREBOOK_INTERVAL = 25
private const val FAVOURITE_INTERVAL = 10
private const val FOLDER_BUCKET_COUNT = 4
private const val BENCHMARK_PAGE_SIZE = 40
private const val SPOTLIGHT_THREE = 3

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
open class SearchBenchmark {
  private lateinit var tempDir: Path
  private lateinit var database: GlorianaDatabase
  private lateinit var dao: SearchDao
  private lateinit var seed: BenchmarkSeed

  @Setup
  fun setUp() {
    tempDir = Files.createTempDirectory("gloriana-search-bench")
    database = Room.databaseBuilder<GlorianaDatabase>(name = tempDir.resolve("bench.db").toString())
      .buildGlorianaDatabase()
    dao = database.searchDao()
    seed = runBlocking { seedTenThousandCharacters() }
  }

  @TearDown
  fun tearDown() {
    database.close()
    tempDir.toFile().deleteRecursively()
  }

  @Benchmark
  fun ftsPrefixQuery(): Int = runBlocking {
    dao.characters(
      CharacterSearchQuery(text = "Kestr", sort = CharacterSort.NewestFirst)
        .toSearchPlan()
        .pageQuery(BENCHMARK_PAGE_SIZE, 0),
    ).size
  }

  @Benchmark
  fun ftsWithFiltersAndNameSort(): Int = runBlocking {
    dao.characters(
      CharacterSearchQuery(
        text = "expedition",
        includeTagIds = setOf(seed.evenTagId),
        excludeTagIds = setOf(seed.oddTagId),
        folderId = seed.storiesFolderId,
        favouritesOnly = true,
        hasLorebook = true,
        sort = CharacterSort.Name,
      ).toSearchPlan().pageQuery(BENCHMARK_PAGE_SIZE, 0),
    ).size
  }

  @Benchmark
  fun cjkSubstringQuery(): Int = runBlocking {
    dao.characters(
      CharacterSearchQuery(text = "灯台の物", sort = CharacterSort.NewestFirst)
        .toSearchPlan()
        .pageQuery(BENCHMARK_PAGE_SIZE, 0),
    ).size
  }

  @Benchmark
  fun cjkRunWithFilters(): Int = runBlocking {
    dao.characters(
      CharacterSearchQuery(
        text = "記録",
        includeTagIds = setOf(seed.evenTagId),
        folderId = seed.storiesFolderId,
        favouritesOnly = true,
        sort = CharacterSort.Name,
      ).toSearchPlan().pageQuery(BENCHMARK_PAGE_SIZE, 0),
    ).size
  }

  private data class BenchmarkSeed(
    val storiesFolderId: Uuid,
    val fantasyFolderId: Uuid,
    val maritimeFolderId: Uuid,
    val evenTagId: Uuid,
    val oddTagId: Uuid,
    val expeditionTagId: Uuid,
    val lorebookId: Uuid,
  )

  private suspend fun seedTenThousandCharacters(): BenchmarkSeed {
    val ids = BenchmarkSeed(
      storiesFolderId = UuidV7IdFactory.newId(),
      fantasyFolderId = UuidV7IdFactory.newId(),
      maritimeFolderId = UuidV7IdFactory.newId(),
      evenTagId = UuidV7IdFactory.newId(),
      oddTagId = UuidV7IdFactory.newId(),
      expeditionTagId = UuidV7IdFactory.newId(),
      lorebookId = UuidV7IdFactory.newId(),
    )
    database.useWriterConnection { transaction ->
      transaction.immediateTransaction {
        insertBaseRows(ids)
        for (index in 1..BENCHMARK_CHARACTER_COUNT) {
          insertCharacterRow(index, ids)
        }
      }
    }
    return ids
  }

  private suspend fun androidx.room.TransactionScope<*>.insertBaseRows(ids: BenchmarkSeed) {
    execSql(
      "INSERT INTO folders (id, itemKind, name, parentId, updatedAt) VALUES " +
        "(X'${ids.storiesFolderId.toHexString()}', 'character', 'Stories', NULL, 1), " +
        "(X'${ids.fantasyFolderId.toHexString()}', 'character', 'Fantasy', " +
        "X'${ids.storiesFolderId.toHexString()}', 2), " +
        "(X'${ids.maritimeFolderId.toHexString()}', 'character', 'Maritime', " +
        "X'${ids.storiesFolderId.toHexString()}', 3)",
    )
    execSql(
      "INSERT INTO tags (id, name, nameKey, updatedAt) VALUES " +
        "(X'${ids.evenTagId.toHexString()}', 'corpus-even', 'corpus-even', 1), " +
        "(X'${ids.oddTagId.toHexString()}', 'corpus-odd', 'corpus-odd', 2), " +
        "(X'${ids.expeditionTagId.toHexString()}', 'expedition', 'expedition', 3)",
    )
    execSql(
      "INSERT INTO lorebooks (id, name, global, extra, createdAt, updatedAt, folderId, favourite, tagsText) " +
        "VALUES (X'${ids.lorebookId.toHexString()}', 'Shared Codex', 0, '{}', 1, 1, NULL, 0, '')",
    )
  }

  private suspend fun androidx.room.TransactionScope<*>.insertCharacterRow(index: Int, ids: BenchmarkSeed) {
    val idHex = UuidV7IdFactory.newId().toHexString()
    val isEven = index % 2 == 0
    val folderHex = folderFor(index, ids)?.let { "X'${it.toHexString()}'" } ?: "NULL"
    val name = characterNameFor(index)
    val description = if (index == SPOTLIGHT_THREE) {
      "古い港の天文台で潮汐と星座を記録する観測員。"
    } else {
      "Synthetic expedition description number $index with caldera thermals."
    }
    val notes = if (index == SPOTLIGHT_THREE) {
      "青い灯台の物語に合わせた静かな語り口。"
    } else {
      "Synthetic creator note number $index."
    }
    val favourite = if (index % FAVOURITE_INTERVAL == 0) 1 else 0
    val tagsText = if (isEven) "corpus-even expedition" else "corpus-odd"
    val sortKey = nameSortKey(name)
    execSql(
      "INSERT INTO characters (id, name, nickname, description, personality, scenario, firstMessage, " +
        "exampleMessages, creator, characterVersion, creatorNotes, systemPrompt, postHistoryInstructions, " +
        "avatarHash, keptFields, cardJson, nameKey, creatorKey, importedAt, updatedAt, cardLorebookNone, " +
        "note_text, note_depth, note_role, pronoun_subject, pronoun_objective, pronoun_possessive, " +
        "pronoun_possessivePronoun, pronoun_reflexive, folderId, favourite, tagsText, nameSortKey) VALUES (" +
        "X'$idHex', '$name', '', '$description', '', '', '', '', 'synthetic-author-$index', '1.0', " +
        "'$notes', '', '', NULL, '{}', '{}', '$name', 'synthetic-author-$index', $index, $index, 0, " +
        "'', 4, 'system', NULL, NULL, NULL, NULL, NULL, $folderHex, $favourite, '$tagsText', '$sortKey')",
    )
    val primaryTagHex = (if (isEven) ids.evenTagId else ids.oddTagId).toHexString()
    execSql(
      "INSERT INTO item_tags (tagId, itemKind, itemId, position, updatedAt) " +
        "VALUES (X'$primaryTagHex', 'character', X'$idHex', 0, $index)",
    )
    if (isEven) {
      execSql(
        "INSERT INTO item_tags (tagId, itemKind, itemId, position, updatedAt) " +
          "VALUES (X'${ids.expeditionTagId.toHexString()}', 'character', X'$idHex', 1, $index)",
      )
    }
    if (index % LOREBOOK_INTERVAL == 0) {
      execSql(
        "INSERT INTO lorebook_attachments (lorebookId, targetKind, targetId, broughtByFile, pickedForCard, " +
          "attachedAt, updatedAt) VALUES (X'${ids.lorebookId.toHexString()}', 'character', X'$idHex', 1, 0, " +
          "$index, $index)",
      )
    }
  }

  private fun folderFor(index: Int, ids: BenchmarkSeed): Uuid? = when (index % FOLDER_BUCKET_COUNT) {
    0 -> ids.fantasyFolderId
    1 -> ids.maritimeFolderId
    2 -> ids.storiesFolderId
    else -> null
  }
}

private suspend fun androidx.room.TransactionScope<*>.execSql(sql: String) {
  usePrepared(sql) { it.step() }
}

private fun characterNameFor(index: Int): String = when (index) {
  1 -> "Kestrel Vance"
  2 -> "Kestrel Thorne"
  SPOTLIGHT_THREE -> "星野葵"
  else -> "Archive Figure $index${if (index % CJK_INTERVAL == 0) "・記録" else ""}"
}
