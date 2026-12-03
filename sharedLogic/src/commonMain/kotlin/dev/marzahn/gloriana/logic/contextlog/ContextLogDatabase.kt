package dev.marzahn.gloriana.logic.contextlog

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.storage.StorageConverters
import dev.marzahn.gloriana.logic.storage.withDriver
import dev.marzahn.gloriana.logic.tokens.CountKind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal const val CONTEXT_LOG_FILE_NAME = "logs.db"
private const val CONTEXT_LOGS_TABLE = "context_logs"
private const val NEWEST_FIRST = "ORDER BY rowid DESC"

@Entity(tableName = CONTEXT_LOGS_TABLE, primaryKeys = ["id"], indices = [Index("chatId")])
internal data class ContextLogEntity(@Embedded val summary: ContextLogSummaryColumns, val details: String)

internal data class ContextLogSummaryColumns(
  val id: Uuid,
  val chatId: Uuid,
  val sentAt: Long,
  val kind: RequestKind,
  val failure: RequestFailure?,
  val model: String,
  val totalTokens: Int,
  val totalKind: CountKind,
  val latestMessage: String,
  @ColumnInfo(defaultValue = "User") val latestMessageBy: MessageRole,
  @ColumnInfo(defaultValue = "") val writesAs: String,
)

@Dao
internal interface ContextLogDao {
  @Insert
  suspend fun insert(log: ContextLogEntity)

  @Query(
    "SELECT id, chatId, sentAt, kind, failure, model, totalTokens, totalKind, " +
      "latestMessage, latestMessageBy, writesAs FROM $CONTEXT_LOGS_TABLE WHERE chatId = :chatId $NEWEST_FIRST",
  )
  fun summaries(chatId: Uuid): Flow<List<ContextLogSummaryColumns>>

  @Query("SELECT * FROM $CONTEXT_LOGS_TABLE WHERE id = :id")
  fun log(id: Uuid): Flow<ContextLogEntity?>

  @Query("UPDATE $CONTEXT_LOGS_TABLE SET failure = :failure WHERE id = :id")
  suspend fun markFailed(id: Uuid, failure: RequestFailure)

  @Query(
    "DELETE FROM $CONTEXT_LOGS_TABLE WHERE chatId = :chatId AND id NOT IN " +
      "(SELECT id FROM $CONTEXT_LOGS_TABLE WHERE chatId = :chatId $NEWEST_FIRST LIMIT :kept)",
  )
  suspend fun keepNewest(chatId: Uuid, kept: Int)

  @Query(
    "DELETE FROM $CONTEXT_LOGS_TABLE WHERE rowid = " +
      "(SELECT rowid FROM $CONTEXT_LOGS_TABLE ORDER BY rowid LIMIT 1)",
  )
  suspend fun deleteOldest(): Int

  @Query("DELETE FROM $CONTEXT_LOGS_TABLE WHERE chatId IN (:chatIds)")
  suspend fun deleteOf(chatIds: Set<Uuid>)

  @Query("SELECT id FROM $CONTEXT_LOGS_TABLE WHERE id IN (:ids)")
  suspend fun existing(ids: Set<Uuid>): List<Uuid>

  @Query("SELECT DISTINCT chatId FROM $CONTEXT_LOGS_TABLE")
  suspend fun chatIds(): List<Uuid>
}

internal const val CONTEXT_LOG_VERSION = 2
private const val FIRST_CONTEXT_LOG_VERSION = 1

internal object AddAuthors : Migration(FIRST_CONTEXT_LOG_VERSION, CONTEXT_LOG_VERSION) {
  override fun migrate(connection: SQLiteConnection) {
    connection.execSQL(
      "ALTER TABLE `$CONTEXT_LOGS_TABLE` ADD COLUMN `latestMessageBy` TEXT NOT NULL DEFAULT 'User'",
    )
    connection.execSQL("ALTER TABLE `$CONTEXT_LOGS_TABLE` ADD COLUMN `writesAs` TEXT NOT NULL DEFAULT ''")
  }
}

@Database(entities = [ContextLogEntity::class], version = CONTEXT_LOG_VERSION)
@TypeConverters(StorageConverters::class)
abstract class ContextLogDatabase : RoomDatabase() {
  internal abstract fun contextLogDao(): ContextLogDao
}

internal fun RoomDatabase.Builder<ContextLogDatabase>.buildContextLogDatabase(
  queries: CoroutineDispatcher,
  driver: SQLiteDriver = BundledSQLiteDriver(),
): ContextLogDatabase = withDriver(queries, driver).addMigrations(AddAuthors).build()
