package dev.marzahn.gloriana.ui.setup

import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.ui.chats.chatGreetings
import dev.marzahn.gloriana.ui.chats.greetingCaseOf
import dev.marzahn.gloriana.ui.connections.ConnectionReads
import dev.marzahn.gloriana.ui.connections.hostOf
import dev.marzahn.gloriana.ui.personas.DefaultPersonaName
import dev.marzahn.gloriana.ui.state.DefaultMarked
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class SetupLibraryReads(
  private val connections: ConnectionReads,
  private val characters: CharacterRepository,
  private val assets: AssetFiles,
  private val personaName: DefaultPersonaName,
) {
  fun library(): Flow<SetupLibrary> = combine(
    connections.default().map { it?.toSetup() },
    setupCharacters(),
    personaName.current,
    ::SetupLibrary,
  )

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun setupCharacters(): Flow<SetupCharacters> = characters.characters().flatMapLatest { summaries ->
    val shown = summaries.map { it.toSetup() }
    when (shown.size) {
      0 -> flowOf(SetupCharacters.None)
      1 -> shown.single().let { only -> greeting(only.id).map { SetupCharacters.One(only, it) } }
      else -> flowOf(SetupCharacters.Several(shown))
    }
  }

  private fun greeting(id: Uuid): Flow<OnlyCharactersGreeting> =
    characters.storedCharacter(id).filterNotNull().map {
      when (it) {
        is StoredCharacter.Readable -> OnlyCharactersGreeting.Read(greetingCaseOf(it.character.chatGreetings()))
        is StoredCharacter.Unreadable -> OnlyCharactersGreeting.CardUnreadable
      }
    }

  private fun CharacterSummary.toSetup() = SetupCharacter(
    id = id,
    name = name,
    avatarPath = avatar?.let(assets::pathOf),
    creator = creator,
    version = characterVersion,
  )
}

private fun DefaultMarked<Connection>.toSetup() =
  SetupConnection(row.fields.name, row.fields.model, hostOf(row.fields.baseUrl), showDefaultMark)
