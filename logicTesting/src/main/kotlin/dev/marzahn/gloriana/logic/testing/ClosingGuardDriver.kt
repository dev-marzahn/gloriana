package dev.marzahn.gloriana.logic.testing

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.marzahn.gloriana.logic.contextlog.ContextLogDatabase
import dev.marzahn.gloriana.logic.contextlog.desktopContextLogDatabase
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.desktopGlorianaDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.nio.file.Path

fun guardedGlorianaDatabase(directory: Path, queries: CoroutineDispatcher = Dispatchers.IO): GlorianaDatabase =
  desktopGlorianaDatabase(directory, ClosingGuardDriver(BundledSQLiteDriver()), queries)

fun guardedContextLogDatabase(directory: Path, queries: CoroutineDispatcher = Dispatchers.IO): ContextLogDatabase =
  desktopContextLogDatabase(directory, ClosingGuardDriver(BundledSQLiteDriver()), queries)

class ClosingGuardDriver(private val driver: SQLiteDriver) : SQLiteDriver by driver {
  override fun open(fileName: String): SQLiteConnection = GuardedConnection(driver.open(fileName))
}

private class GuardedConnection(private val connection: SQLiteConnection) : SQLiteConnection {
  private val lock = Any()

  override fun inTransaction(): Boolean = synchronized(lock) { connection.inTransaction() }

  override fun prepare(sql: String): SQLiteStatement =
    synchronized(lock) { GuardedStatement(connection.prepare(sql), lock) }

  override fun close() = synchronized(lock) { connection.close() }
}

private class GuardedStatement(private val statement: SQLiteStatement, private val lock: Any) : SQLiteStatement {
  private inline fun <T> guarded(call: SQLiteStatement.() -> T): T = synchronized(lock) { statement.call() }

  override fun bindBlob(index: Int, value: ByteArray) = guarded { bindBlob(index, value) }

  override fun bindDouble(index: Int, value: Double) = guarded { bindDouble(index, value) }

  override fun bindLong(index: Int, value: Long) = guarded { bindLong(index, value) }

  override fun bindText(index: Int, value: String) = guarded { bindText(index, value) }

  override fun bindNull(index: Int) = guarded { bindNull(index) }

  override fun getBlob(index: Int): ByteArray = guarded { getBlob(index) }

  override fun getDouble(index: Int): Double = guarded { getDouble(index) }

  override fun getLong(index: Int): Long = guarded { getLong(index) }

  override fun getText(index: Int): String = guarded { getText(index) }

  override fun isNull(index: Int): Boolean = guarded { isNull(index) }

  override fun getColumnCount(): Int = guarded { getColumnCount() }

  override fun getColumnName(index: Int): String = guarded { getColumnName(index) }

  override fun getColumnType(index: Int): Int = guarded { getColumnType(index) }

  override fun step(): Boolean = guarded { step() }

  override fun reset() = guarded { reset() }

  override fun clearBindings() = guarded { clearBindings() }

  override fun close() = guarded { close() }
}
