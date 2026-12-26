package dev.marzahn.gloriana.ui.setup

import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.ui.connections.ConnectionReads
import dev.marzahn.gloriana.ui.connections.hostOf
import dev.marzahn.gloriana.ui.personas.DefaultPersonaName
import dev.marzahn.gloriana.ui.state.DefaultMarked
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class SetupLibraryReads(
  private val connections: ConnectionReads,
  private val characters: CharacterRepository,
  private val assets: AssetFiles,
  private val personaName: DefaultPersonaName,
) {
  fun library(): Flow<SetupLibrary> = combine(
    connections.default().map { it?.toSetup() },
    characters.characters().map { summaries -> summaries.map { it.toSetup() } },
    personaName.current,
    ::SetupLibrary,
  )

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
