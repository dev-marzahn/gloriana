package dev.marzahn.gloriana.logic.characters.storage

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import dev.marzahn.gloriana.logic.characters.CharacterNote
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.noteRoleOf
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.nameSortKey
import kotlin.uuid.Uuid

internal const val CHARACTERS_TABLE = "characters"
internal const val CHARACTER_GREETINGS_TABLE = "character_greetings"
internal const val CHARACTER_ASSETS_TABLE = "character_assets"

internal val CharactersEntityType = EntityType(CHARACTERS_TABLE)
internal val CharacterGreetingsEntityType = EntityType(CHARACTER_GREETINGS_TABLE)
internal val CharacterAssetsEntityType = EntityType(CHARACTER_ASSETS_TABLE)

@Entity(
  tableName = CHARACTERS_TABLE,
  indices = [
    Index("importedAt"),
    Index("nameSortKey", "name", "id"),
    Index("nameKey", "creatorKey"),
    Index("folderId"),
    Index("favourite"),
  ],
)
@TypeConverters(NoteRoleConverters::class)
internal data class CharacterEntity(
  @PrimaryKey val id: Uuid,
  val name: String,
  val nickname: String,
  val description: String,
  val personality: String,
  val scenario: String,
  val firstMessage: String,
  val exampleMessages: String,
  val creator: String,
  val characterVersion: String,
  val creatorNotes: String,
  val systemPrompt: String,
  val postHistoryInstructions: String,
  @Embedded(prefix = "note_") val characterNote: CharacterNote?,
  @Embedded(prefix = "pronoun_") val pronouns: Pronouns,
  val avatarHash: String?,
  val keptFields: String,
  val cardJson: String,
  val nameKey: String,
  val creatorKey: String,
  val importedAt: Long,
  val updatedAt: Long,
  @ColumnInfo(defaultValue = "0") val cardLorebookNone: Boolean,
  val folderId: Uuid? = null,
  @ColumnInfo(defaultValue = "0") val favourite: Boolean = false,
  @ColumnInfo(defaultValue = "''") val tagsText: String = "",
  @ColumnInfo(defaultValue = "''") val nameSortKey: String = nameSortKey(name),
)

internal enum class GreetingKind {
  Alternate,
  GroupOnly,
  ;

  val stored: String get() = name

  companion object {
    private val byStored = entries.associateBy { it.stored }

    fun ofStored(text: String): GreetingKind? = byStored[text]
  }
}

@Entity(
  tableName = CHARACTER_GREETINGS_TABLE,
  foreignKeys = [
    ForeignKey(entity = CharacterEntity::class, parentColumns = ["id"], childColumns = ["characterId"]),
  ],
  indices = [Index("characterId")],
)
internal data class CharacterGreetingEntity(
  @PrimaryKey val id: Uuid,
  val characterId: Uuid,
  val kind: String,
  val position: Int,
  val text: String,
  val updatedAt: Long,
)

@Entity(
  tableName = CHARACTER_ASSETS_TABLE,
  foreignKeys = [
    ForeignKey(entity = CharacterEntity::class, parentColumns = ["id"], childColumns = ["characterId"]),
  ],
  indices = [Index("characterId"), Index("hash")],
)
internal data class CharacterAssetEntity(
  @PrimaryKey val id: Uuid,
  val characterId: Uuid,
  val position: Int,
  val type: String,
  val name: String,
  val extension: String,
  val hash: String?,
  val uri: String?,
  val otherKeys: String,
  val updatedAt: Long,
)

internal data class CharacterRows(
  @Embedded val character: CharacterEntity,
  @Relation(parentColumn = "id", entityColumn = "characterId")
  val greetings: List<CharacterGreetingEntity>,
  @Relation(parentColumn = "id", entityColumn = "characterId")
  val assets: List<CharacterAssetEntity>,
)

internal data class CharacterSummaryRow(
  val id: Uuid,
  val name: String,
  val avatarHash: String?,
  val creator: String,
  val characterVersion: String,
)

internal data class CharacterLastChattedSummaryRow(
  @Embedded val summary: CharacterSummaryRow,
  val lastChattedAt: Long?,
)

internal object NoteRoleConverters {
  @TypeConverter
  fun noteRoleToText(role: PromptRole): String = role.key

  @TypeConverter
  fun textToNoteRole(text: String): PromptRole = noteRoleOf(text)
}
