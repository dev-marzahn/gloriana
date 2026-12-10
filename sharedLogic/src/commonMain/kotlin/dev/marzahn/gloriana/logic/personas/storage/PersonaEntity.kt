package dev.marzahn.gloriana.logic.personas.storage

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.storage.EntityType
import kotlin.uuid.Uuid

internal const val PERSONAS_TABLE = "personas"

internal val PersonasEntityType = EntityType(PERSONAS_TABLE)

@Entity(tableName = PERSONAS_TABLE)
internal data class PersonaEntity(
  @PrimaryKey val id: Uuid,
  val name: String,
  val description: String,
  val personaLabel: String,
  val personaNote: String,
  @Embedded(prefix = "pronoun_") val pronouns: Pronouns,
  val avatarHash: String?,
  val position: Long,
  val updatedAt: Long,
) {
  val persona: Persona
    get() = Persona(
      id,
      PersonaFields(
        name = name,
        description = description,
        personaLabel = personaLabel,
        personaNote = personaNote,
        pronouns = pronouns,
        avatar = avatarHash?.let(AssetHash::parsedOrNull),
      ),
    )
}

internal fun PersonaFields.toEntity(id: Uuid, position: Long, updatedAt: Long) = PersonaEntity(
  id = id,
  name = name,
  description = description,
  personaLabel = personaLabel,
  personaNote = personaNote,
  pronouns = pronouns,
  avatarHash = avatar?.hex,
  position = position,
  updatedAt = updatedAt,
)
