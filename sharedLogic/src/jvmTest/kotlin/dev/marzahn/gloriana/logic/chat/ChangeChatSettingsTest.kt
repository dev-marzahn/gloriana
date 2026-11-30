package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.connection.draft
import dev.marzahn.gloriana.logic.personas.wren
import dev.marzahn.gloriana.logic.settings.DefaultedDeleteResult
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class ChangeChatSettingsTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aChatTakesTheNewPersonaPresetAndConnection() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character()))
      val wren = library.personas.created(wren())
      val preset = library.presets.imported("minimal.json")
      val connection = library.connections.created(draft())

      assertEquals(ChatChangeResult.Changed, library.repository.change(chat.id, ChatSettingChange.Persona(wren.id)))
      assertEquals(ChatChangeResult.Changed, library.repository.change(chat.id, ChatSettingChange.Preset(preset.id)))
      assertEquals(
        ChatChangeResult.Changed,
        library.repository.change(chat.id, ChatSettingChange.Connection(connection.id)),
      )

      assertEquals(
        chat.copy(personaId = wren.id, presetId = preset.id, connectionId = connection.id),
        library.stored(chat.id),
      )
    }
  }

  @Test
  fun aPickDeletedMeanwhileChangesNothing() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character()))
      val wren = library.personas.created(wren())
      assertEquals(DefaultedDeleteResult.Deleted, library.personas.repository.delete(wren.id))

      val changed = library.repository.change(chat.id, ChatSettingChange.Persona(wren.id))

      assertEquals(ChatChangeResult.PickedGone, changed)
      assertEquals(chat, library.stored(chat.id))
    }
  }

  @Test
  fun aChatDeletedMeanwhileSaysSo() = runTest {
    ChatLibrary(directory).use { library ->
      val wren = library.personas.created(wren())

      val changed = library.repository.change(Uuid.random(), ChatSettingChange.Persona(wren.id))

      assertEquals(ChatChangeResult.ChatGone, changed)
    }
  }
}
