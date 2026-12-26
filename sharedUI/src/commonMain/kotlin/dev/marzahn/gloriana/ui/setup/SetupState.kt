package dev.marzahn.gloriana.ui.setup

import dev.marzahn.gloriana.ui.characters.ImportState
import dev.marzahn.gloriana.ui.chats.GreetingCase
import dev.marzahn.gloriana.ui.personas.NameProblem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.setup_step_character
import dev.marzahn.gloriana.ui.resources.setup_step_connection
import dev.marzahn.gloriana.ui.resources.setup_step_first_chat
import dev.marzahn.gloriana.ui.resources.setup_step_you
import org.jetbrains.compose.resources.StringResource
import kotlin.uuid.Uuid

data class StepProgress(val number: Int, val total: Int, val label: StringResource)

enum class SetupStep(private val progressLabel: StringResource?, val skippable: Boolean) {
  Welcome(progressLabel = null, skippable = false),
  Connection(Res.string.setup_step_connection, skippable = true),
  Character(Res.string.setup_step_character, skippable = true),
  You(Res.string.setup_step_you, skippable = true),
  FirstChat(Res.string.setup_step_first_chat, skippable = false),
  ;

  val progress: StepProgress?
    get() = progressLabel?.let { StepProgress(counted.indexOf(this) + 1, counted.size, it) }

  fun next(): SetupStep = entries.getOrElse(ordinal + 1) { this }

  fun previous(): SetupStep = entries.getOrElse(ordinal - 1) { this }

  companion object {
    private val counted: List<SetupStep> = entries.filter { it.progressLabel != null }
  }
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

sealed interface OnlyCharactersGreeting {
  data class Read(val case: GreetingCase) : OnlyCharactersGreeting

  data object CardUnreadable : OnlyCharactersGreeting
}

sealed interface SetupCharacters {
  val all: List<SetupCharacter>

  data object None : SetupCharacters {
    override val all: List<SetupCharacter> = emptyList()
  }

  data class One(val character: SetupCharacter, val greeting: OnlyCharactersGreeting) : SetupCharacters {
    override val all: List<SetupCharacter> = listOf(character)
  }

  data class Several(override val all: List<SetupCharacter>) : SetupCharacters
}

data class SetupLibrary(
  val connection: SetupConnection?,
  val characters: SetupCharacters,
  val personaName: String?,
) {
  val firstStepNotDone: SetupStep
    get() = when {
      connection == null -> SetupStep.Connection
      characters.all.isEmpty() -> SetupStep.Character
      else -> SetupStep.You
    }

  val anythingDone: Boolean get() = connection != null || characters.all.isNotEmpty()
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
      get() = library.characters.all.firstOrNull { it.id == picked } ?: library.characters.all.firstOrNull()

    val noCharacter: Boolean get() = library.characters.all.isEmpty() && imports.running.isEmpty()
  }
}

sealed interface SetupIntent {
  data object Start : SetupIntent

  data object Next : SetupIntent

  data object SaveName : SetupIntent

  data object Back : SetupIntent

  data object SkipStep : SetupIntent

  data object Retry : SetupIntent

  data class Pick(val id: Uuid) : SetupIntent

  data class TypeName(val name: String) : SetupIntent
}
