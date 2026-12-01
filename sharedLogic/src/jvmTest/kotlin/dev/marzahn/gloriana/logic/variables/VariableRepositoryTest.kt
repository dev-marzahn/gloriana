package dev.marzahn.gloriana.logic.variables

import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.variables.storage.ChatVariablesEntityType
import dev.marzahn.gloriana.logic.variables.storage.GlobalVariablesEntityType
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class VariableRepositoryTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun chatAndGlobalVariablesAreSetChangedAndRemovedWithTombstones() = runTest {
    LorebookLibrary(directory).use { library ->
      val chat = library.chats.started(library.chats.newChat(library.chats.character()))
      val other = library.chats.started(library.chats.newChat(library.chats.character(name = "Bo")))
      val variables = library.variables
      variables.write(
        chat.id,
        VariableWrites(
          chat = mapOf("mood" to VariableWrite.Set("calm"), "gold" to VariableWrite.Set("3")),
          global = mapOf("day" to VariableWrite.Set("1")),
        ),
      )

      val written = variables.write(
        chat.id,
        VariableWrites(
          chat = mapOf("mood" to VariableWrite.Removed, "gold" to VariableWrite.Set("5")),
          global = mapOf("day" to VariableWrite.Set("2"), "missing" to VariableWrite.Removed),
        ),
      )

      assertEquals(VariableWriteResult.Written, written)
      assertEquals(mapOf("gold" to "5"), variables.chat(chat.id))
      assertEquals(emptyMap(), variables.chat(other.id))
      assertEquals(mapOf("day" to "2"), variables.global())
      assertEquals(1, library.tombstoneKeys(ChatVariablesEntityType).size)
      assertEquals(emptyList(), library.tombstoneKeys(GlobalVariablesEntityType))
    }
  }

  @Test
  fun aWriteForAChatThatIsGoneStoresNothing() = runTest {
    LorebookLibrary(directory).use { library ->
      val missing = Uuid.random()

      val written = library.variables.write(
        missing,
        VariableWrites(
          chat = mapOf("mood" to VariableWrite.Set("calm")),
          global = mapOf("day" to VariableWrite.Set("1")),
        ),
      )

      assertEquals(VariableWriteResult.ChatGone, written)
      assertEquals(emptyMap(), library.variables.chat(missing))
      assertEquals(emptyMap(), library.variables.global())
    }
  }
}
