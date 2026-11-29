package dev.marzahn.gloriana.ui.setup

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.settings.LibrarySetting
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.setup_end_not_saved
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.serializer
import org.jetbrains.compose.resources.getString

enum class SetupGate { Checking, Shown, Ended }

private val SetupEnded = LibrarySetting("firstSetupEnded", Boolean.serializer())

class FirstSetup(
  private val settings: LibrarySettings,
  private val chats: ChatRepository,
  private val messages: AppMessages,
  private val scope: ApplicationScope,
) {
  private val mutableGate = MutableStateFlow(SetupGate.Checking)

  val gate: StateFlow<SetupGate> = mutableGate.asStateFlow()

  init {
    scope.launch {
      val decided = failingAs(SetupGate.Ended) { if (shouldShow()) SetupGate.Shown else SetupGate.Ended }
      mutableGate.compareAndSet(SetupGate.Checking, decided)
    }
  }

  fun end(): Job {
    mutableGate.value = SetupGate.Ended
    return scope.launch {
      val saved = failingAs(false) {
        settings.write(SetupEnded, true)
        true
      }
      if (!saved) messages.show(AppMessage(getString(Res.string.setup_end_not_saved)))
    }
  }

  private suspend fun shouldShow(): Boolean = settings.read(SetupEnded) != true && chats.chats().first().isEmpty()
}
