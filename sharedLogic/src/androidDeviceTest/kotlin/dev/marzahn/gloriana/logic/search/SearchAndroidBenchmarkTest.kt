package dev.marzahn.gloriana.logic.search

import android.util.Log
import androidx.room.Room
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.logic.characters.CharacterNote
import dev.marzahn.gloriana.logic.characters.NoteRole
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.storage.CharacterEntity
import dev.marzahn.gloriana.logic.folders.storage.FolderEntity
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentEntity
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookEntity
import dev.marzahn.gloriana.logic.search.storage.SearchDao
import dev.marzahn.gloriana.logic.search.storage.toSearchPlan
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.buildGlorianaDatabase
import dev.marzahn.gloriana.logic.tags.storage.ItemTagEntity
import dev.marzahn.gloriana.logic.tags.storage.TagEntity
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.test.assertTrue
import kotlin.time.DurationUnit
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

private const val TEN_THOUSAND_ANDROID = 10_000
private const val ANDROID_WARMUP_RUNS = 5
private const val ANDROID_MEASURED_RUNS = 50
private const val ANDROID_PAGE_SIZE = 40
private const val ANDROID_P95_PERCENTILE = 0.95
private const val ANDROID_CJK_INTERVAL = 40
private const val ANDROID_FAVOURITE_INTERVAL = 10
private const val ANDROID_LOREBOOK_INTERVAL = 25
private const val ANDROID_FOLDER_BUCKETS = 4
private const val ANDROID_NOTE_DEPTH = 4
private const val ANDROID_TS_TWO = 2L
private const val ANDROID_TS_THREE = 3L
private const val ANDROID_SPOTLIGHT_THREE = 3

@RunWith(AndroidJUnit4::class)
class SearchAndroidBenchmarkTest {
  @Test
  fun tenThousandCharacterSearchReportsP95OnDevice() = runBlocking {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val dbFile = File(context.cacheDir, "search-bench-${System.nanoTime()}.db")
    val database = Room.databaseBuilder<GlorianaDatabase>(context = context, name = dbFile.absolutePath)
      .buildGlorianaDatabase()
    try {
      val ids = seedTenThousand(database)
      val dao = database.searchDao()
      for ((label, query) in benchmarkCases(ids)) {
        measureAndLog(dao, label, query)
      }
    } finally {
      database.close()
      dbFile.delete()
      File("${dbFile.absolutePath}-wal").delete()
      File("${dbFile.absolutePath}-shm").delete()
    }
  }

  private fun benchmarkCases(ids: SeedIds): List<Pair<String, CharacterSearchQuery>> = listOf(
    "fts-prefix" to CharacterSearchQuery(text = "Kestr", sort = CharacterSort.NewestFirst),
    "fts-filters-name" to CharacterSearchQuery(
      text = "expedition",
      includeTagIds = setOf(ids.evenTagId),
      excludeTagIds = setOf(ids.oddTagId),
      folderId = ids.storiesFolderId,
      favouritesOnly = true,
      hasLorebook = true,
      sort = CharacterSort.Name,
    ),
    "cjk-substring" to CharacterSearchQuery(text = "灯台の物", sort = CharacterSort.NewestFirst),
    "cjk-filters-name" to CharacterSearchQuery(
      text = "記録",
      includeTagIds = setOf(ids.evenTagId),
      folderId = ids.storiesFolderId,
      favouritesOnly = true,
      sort = CharacterSort.Name,
    ),
  )

  private suspend fun measureAndLog(dao: SearchDao, label: String, query: CharacterSearchQuery) {
    val plan = query.toSearchPlan()
    repeat(ANDROID_WARMUP_RUNS) { dao.characters(plan.pageQuery(ANDROID_PAGE_SIZE, 0)) }
    val mark = TimeSource.Monotonic
    val samplesMs = DoubleArray(ANDROID_MEASURED_RUNS)
    var lastCount = 0
    for (i in 0 until ANDROID_MEASURED_RUNS) {
      val start = mark.markNow()
      lastCount = dao.characters(plan.pageQuery(ANDROID_PAGE_SIZE, 0)).size
      samplesMs[i] = start.elapsedNow().toDouble(DurationUnit.MILLISECONDS)
    }
    samplesMs.sort()
    val p50 = samplesMs[ANDROID_MEASURED_RUNS / 2]
    val p95 = samplesMs[((ANDROID_MEASURED_RUNS - 1) * ANDROID_P95_PERCENTILE).toInt()]
    val max = samplesMs.last()
    val line = String.format(
      Locale.US,
      "SEARCH_BENCH_ANDROID %s count=%d p50=%.2fms p95=%.2fms max=%.2fms",
      label,
      lastCount,
      p50,
      p95,
      max,
    )
    Log.i("SearchBench", line)
    assertTrue(lastCount > 0, "Expected matches for $label")
  }

  private data class SeedIds(
    val storiesFolderId: Uuid,
    val fantasyFolderId: Uuid,
    val maritimeFolderId: Uuid,
    val evenTagId: Uuid,
    val oddTagId: Uuid,
    val expeditionTagId: Uuid,
    val lorebookId: Uuid,
  )

  private suspend fun seedTenThousand(database: GlorianaDatabase): SeedIds {
    val ids = SeedIds(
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
        insertBaseRecords(database, ids)
        for (index in 1..TEN_THOUSAND_ANDROID) {
          insertCharacter(database, index, ids)
        }
      }
    }
    return ids
  }

  private suspend fun insertBaseRecords(database: GlorianaDatabase, ids: SeedIds) {
    database.folderDao().insert(FolderEntity(ids.storiesFolderId, LibraryItemKind.Character, "Stories", null, 1L))
    database.folderDao().insert(
      FolderEntity(ids.fantasyFolderId, LibraryItemKind.Character, "Fantasy", ids.storiesFolderId, ANDROID_TS_TWO),
    )
    database.folderDao().insert(
      FolderEntity(ids.maritimeFolderId, LibraryItemKind.Character, "Maritime", ids.storiesFolderId, ANDROID_TS_THREE),
    )
    database.tagDao().insertTag(TagEntity(ids.evenTagId, "corpus-even", "corpus-even", 1L))
    database.tagDao().insertTag(TagEntity(ids.oddTagId, "corpus-odd", "corpus-odd", ANDROID_TS_TWO))
    database.tagDao().insertTag(TagEntity(ids.expeditionTagId, "expedition", "expedition", ANDROID_TS_THREE))
    database.lorebookDao().insert(
      LorebookEntity(ids.lorebookId, "Shared Codex", false, JsonObject(emptyMap()), 1L, 1L),
    )
  }

  private suspend fun insertCharacter(database: GlorianaDatabase, index: Int, ids: SeedIds) {
    val id = UuidV7IdFactory.newId()
    val isEven = index % 2 == 0
    val folderId = folderFor(index, ids)
    val name = characterNameFor(index)
    val description = if (index == ANDROID_SPOTLIGHT_THREE) {
      "古い港の天文台で潮汐と星座を記録する観測員。"
    } else {
      "Synthetic expedition description number $index with caldera thermals."
    }
    val notes = if (index == ANDROID_SPOTLIGHT_THREE) {
      "青い灯台の物語に合わせた静かな語り口。"
    } else {
      "Synthetic creator note number $index."
    }
    val tagsText = if (isEven) "corpus-even expedition" else "corpus-odd"
    database.characterDao().insert(
      CharacterEntity(
        id = id,
        name = name,
        nickname = "",
        description = description,
        personality = "",
        scenario = "",
        firstMessage = "",
        exampleMessages = "",
        creator = "synthetic-author-$index",
        characterVersion = "1.0",
        creatorNotes = notes,
        systemPrompt = "",
        postHistoryInstructions = "",
        characterNote = CharacterNote("", ANDROID_NOTE_DEPTH, NoteRole.System),
        pronouns = Pronouns(),
        avatarHash = null,
        keptFields = "{}",
        cardJson = "{}",
        nameKey = name,
        creatorKey = "synthetic-author-$index",
        importedAt = index.toLong(),
        updatedAt = index.toLong(),
        cardLorebookNone = false,
        folderId = folderId,
        favourite = index % ANDROID_FAVOURITE_INTERVAL == 0,
        tagsText = tagsText,
      ),
    )
    val primaryTagId = if (isEven) ids.evenTagId else ids.oddTagId
    database.tagDao().insertItemTag(ItemTagEntity(primaryTagId, LibraryItemKind.Character, id, 0, index.toLong()))
    if (isEven) {
      database.tagDao().insertItemTag(
        ItemTagEntity(ids.expeditionTagId, LibraryItemKind.Character, id, 1, index.toLong()),
      )
    }
    if (index % ANDROID_LOREBOOK_INTERVAL == 0) {
      database.lorebookAttachmentDao().insert(
        LorebookAttachmentEntity(ids.lorebookId, "character", id, true, false, index.toLong(), index.toLong()),
      )
    }
  }

  private fun folderFor(index: Int, ids: SeedIds): Uuid? = when (index % ANDROID_FOLDER_BUCKETS) {
    0 -> ids.fantasyFolderId
    1 -> ids.maritimeFolderId
    2 -> ids.storiesFolderId
    else -> null
  }

  private fun characterNameFor(index: Int): String = when (index) {
    1 -> "Kestrel Vance"
    2 -> "Kestrel Thorne"
    ANDROID_SPOTLIGHT_THREE -> "星野葵"
    else -> "Archive Figure $index${if (index % ANDROID_CJK_INTERVAL == 0) "・記録" else ""}"
  }
}
