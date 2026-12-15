package dev.marzahn.gloriana.ui.setup

import dev.marzahn.gloriana.ui.characters.ImportState
import dev.marzahn.gloriana.ui.personas.NameProblem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.setup_step_character
import dev.marzahn.gloriana.ui.resources.setup_step_connection
import dev.marzahn.gloriana.ui.resources.setup_step_first_chat
import dev.marzahn.gloriana.ui.resources.setup_step_welcome
import dev.marzahn.gloriana.ui.resources.setup_step_you
import org.jetbrains.compose.resources.StringResource
import kotlin.uuid.Uuid

enum class SetupStep(val label: StringResource, val skippable: Boolean) {
  Welcome(Res.string.setup_step_welcome, skippable = false),
  Connection(Res.string.setup_step_connection, skippable = true),
  Character(Res.string.setup_step_character, skippable = true),
  You(Res.string.setup_step_you, skippable = true),
  FirstChat(Res.string.setup_step_first_chat, skippable = false),
  ;

  val number: Int get() = ordinal + 1

  fun next(): SetupStep = entries.getOrElse(ordinal + 1) { this }

  fun previous(): SetupStep = entries.getOrElse(ordinal - 1) { this }
}

data class SetupConnection(
  val name: String,
  val model: String,
  val host: String,
  val showDefaultMark: Boolean,
)

data class SetupCharacter(
  val id: Uuid,
  val name: String,
  val avatarPath: String?,
  val creator: String,
  val version: String,
)

data class SetupLibrary(
  val connection: SetupConnection?,
  val characters: List<SetupCharacter>,
  val personaName: String?,
) {
  val firstStepNotDone: SetupStep
    get() = when {
      connection == null -> SetupStep.Connection
      characters.isEmpty() -> SetupStep.Character
      else -> SetupStep.You
    }

  val anythingDone: Boolean get() = connection != null || characters.isNotEmpty()
}

data class NameEntry(val typed: String? = null, val saving: Boolean = false, val problem: NameProblem? = null)

sealed interface SetupState {
  data object Loading : SetupState

  data object CouldNotLoad : SetupState

  data class Shown(
    val step: SetupStep,
    val library: SetupLibrary,
    val imports: ImportState,
    val resumed: Boolean,
    val name: NameEntry,
    val picked: Uuid?,
    val importRefused: Boolean = false,
  ) : SetupState {
    val shownName: String get() = name.typed ?: library.personaName.orEmpty()

    val pickedCharacter: SetupCharacter?
      get() = library.characters.firstOrNull { it.id == picked } ?: library.characters.firstOrNull()
  }
}

sealed interface SetupIntent {
  data object Start : SetupIntent

  data object Next : SetupIntent

  data object SaveName : SetupIntent

  data object Back : SetupIntent

  data object SkipStep : SetupIntent

  data object BackToCharacters : SetupIntent

  data object Retry : SetupIntent

  data class Pick(val id: Uuid) : SetupIntent

  data class TypeName(val name: String) : SetupIntent
}
