package dev.marzahn.gloriana.logic.writing

import dev.marzahn.gloriana.logic.connection.ConnectionDeleteResult
import dev.marzahn.gloriana.logic.connection.ConnectionLibrary
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.connection.draft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class WritingSettingsTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun defaultsAreCurrentChatAndShippedPrompt() = runTest {
    ConnectionLibrary(directory).use { library ->
      val expected = WritingSettings(
        prompt = WritingSettings.DEFAULT_PROMPT,
        connection = ConnectionPick.CurrentChat,
      )

      assertEquals(expected, library.writingSettings.current())
      assertEquals(expected, library.writingSettings.observe().first())
    }
  }

  @Test
  fun settingsSaveAndReadBack() = runTest {
    ConnectionLibrary(directory).use { library ->
      val connection = library.created(draft(name = "Editor"))
      val updated = WritingSettings(
        prompt = "Tighten prose and fix typos.",
        connection = ConnectionPick.Chosen(connection.id),
      )

      assertEquals(WritingSettingsSave.Saved, library.writingSettings.save(updated))
      assertEquals(updated, library.writingSettings.current())
      assertEquals(updated, library.writingSettings.observe().first())

      val backToCurrent = updated.copy(connection = ConnectionPick.CurrentChat)
      assertEquals(WritingSettingsSave.Saved, library.writingSettings.save(backToCurrent))
      assertEquals(backToCurrent, library.writingSettings.current())
    }
  }

  @Test
  fun blankPromptAndMissingConnectionAreRefusedWithoutChangingStoredValues() = runTest {
    ConnectionLibrary(directory).use { library ->
      val connection = library.created(draft(name = "Editor"))
      val saved = WritingSettings(
        prompt = "Keep it crisp.",
        connection = ConnectionPick.Chosen(connection.id),
      )
      assertEquals(WritingSettingsSave.Saved, library.writingSettings.save(saved))

      assertEquals(
        WritingSettingsSave.Refused(setOf(WritingSettingsProblem.Prompt)),
        library.writingSettings.save(saved.copy(prompt = "   \n\t ")),
      )
      assertEquals(
        WritingSettingsSave.Refused(setOf(WritingSettingsProblem.ConnectionMissing)),
        library.writingSettings.save(saved.copy(connection = ConnectionPick.Chosen(Uuid.random()))),
      )
      assertEquals(saved, library.writingSettings.current())
    }
  }

  @Test
  fun deletingChosenConnectionFallsBackToDefaultOrCurrentChat() = runTest {
    ConnectionLibrary(directory).use { library ->
      val first = library.created(draft(name = "Default"))
      val second = library.created(draft(name = "Editor"))
      val third = library.created(draft(name = "Unrelated"))

      assertEquals(
        WritingSettingsSave.Saved,
        library.writingSettings.save(WritingSettings(connection = ConnectionPick.Chosen(second.id))),
      )

      assertEquals(ConnectionDeleteResult.Deleted, library.repository.delete(third.id))
      assertEquals(ConnectionPick.Chosen(second.id), library.writingSettings.current().connection)

      assertEquals(ConnectionDeleteResult.Deleted, library.repository.delete(second.id))
      assertEquals(ConnectionPick.Chosen(first.id), library.writingSettings.current().connection)

      assertEquals(ConnectionDeleteResult.Deleted, library.repository.delete(first.id))
      assertEquals(ConnectionPick.CurrentChat, library.writingSettings.current().connection)
    }
  }
}
