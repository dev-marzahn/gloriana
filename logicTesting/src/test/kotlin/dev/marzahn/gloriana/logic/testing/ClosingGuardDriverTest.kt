package dev.marzahn.gloriana.logic.testing

import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.assertTrue

class ClosingGuardDriverTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aStatementClosedWhileItIsBoundFailsInsteadOfCrashing() {
    val driver = ClosingGuardDriver(BundledSQLiteDriver())
    repeat(ROUNDS) { round ->
      val connection = driver.open(directory.resolve("race-$round.db").toString())
      connection.execSQL("CREATE TABLE entries (text TEXT)")
      val statement = connection.prepare("INSERT INTO entries VALUES (?)")
      val failure = AtomicReference<Throwable>()
      val bindingStarted = CountDownLatch(1)
      val binding = thread {
        runCatching {
          try {
            statement.bindText(1, ENTRY_TEXT)
          } finally {
            bindingStarted.countDown()
          }
          while (true) statement.bindText(1, ENTRY_TEXT)
        }.onFailure(failure::set)
      }
      bindingStarted.await()
      statement.close()
      binding.join()
      connection.close()
      assertTrue(failure.get() is SQLiteException, "${failure.get()}")
    }
  }

  private companion object {
    const val ROUNDS = 500
    val ENTRY_TEXT = "entry".repeat(40)
  }
}
