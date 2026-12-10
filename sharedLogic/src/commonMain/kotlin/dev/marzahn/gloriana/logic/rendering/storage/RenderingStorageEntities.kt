package dev.marzahn.gloriana.logic.rendering.storage

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import dev.marzahn.gloriana.logic.storage.EntityType
import kotlin.uuid.Uuid

internal const val MESSAGE_TIER_OVERRIDES_TABLE = "message_tier_overrides"
internal const val CHAT_TIER_OVERRIDES_TABLE = "chat_tier_overrides"
internal const val CHAT_SCRIPTS_ALLOWED_TABLE = "chat_scripts_allowed"
internal const val CHAT_BLOCK_STATES_TABLE = "chat_block_states"

internal val MessageTierOverridesEntityType = EntityType(MESSAGE_TIER_OVERRIDES_TABLE)
internal val ChatTierOverridesEntityType = EntityType(CHAT_TIER_OVERRIDES_TABLE)
internal val ChatScriptsAllowedEntityType = EntityType(CHAT_SCRIPTS_ALLOWED_TABLE)
internal val ChatBlockStatesEntityType = EntityType(CHAT_BLOCK_STATES_TABLE)

internal interface RenderingStateRow {
  val id: Uuid
  val updatedAt: Long
}

internal enum class StoredBlockKind {
  Reasoning,
  Html,
}

@Entity(
  tableName = MESSAGE_TIER_OVERRIDES_TABLE,
  indices = [Index("messageId", unique = true), Index("chatId")],
)
@TypeConverters(RenderingStorageConverters::class)
internal data class MessageTierOverrideEntity(
  @PrimaryKey override val id: Uuid,
  val chatId: Uuid,
  val messageId: Uuid,
  val tier: RenderingTier,
  override val updatedAt: Long,
) : RenderingStateRow

@Entity(
  tableName = CHAT_TIER_OVERRIDES_TABLE,
  indices = [Index("chatId", unique = true)],
)
@TypeConverters(RenderingStorageConverters::class)
internal data class ChatTierOverrideEntity(
  @PrimaryKey override val id: Uuid,
  val chatId: Uuid,
  val tier: RenderingTier,
  override val updatedAt: Long,
) : RenderingStateRow

@Entity(
  tableName = CHAT_SCRIPTS_ALLOWED_TABLE,
  indices = [Index("chatId", unique = true)],
)
internal data class ChatScriptsAllowedEntity(
  @PrimaryKey override val id: Uuid,
  val chatId: Uuid,
  val allowed: Boolean,
  override val updatedAt: Long,
) : RenderingStateRow

@Entity(
  tableName = CHAT_BLOCK_STATES_TABLE,
  indices = [Index("chatId", "kind", "summary", unique = true)],
)
@TypeConverters(RenderingStorageConverters::class)
internal data class ChatBlockStateEntity(
  @PrimaryKey override val id: Uuid,
  val chatId: Uuid,
  val kind: StoredBlockKind,
  val summary: String,
  val open: Boolean,
  override val updatedAt: Long,
) : RenderingStateRow {
  fun toBlockKind(): BlockKind = when (kind) {
    StoredBlockKind.Reasoning -> BlockKind.Reasoning
    StoredBlockKind.Html -> BlockKind.Html(summary)
  }

  companion object {
    fun keyOf(kind: BlockKind): Pair<StoredBlockKind, String> = when (kind) {
      BlockKind.Reasoning -> StoredBlockKind.Reasoning to ""
      is BlockKind.Html -> StoredBlockKind.Html to kind.summary
    }
  }
}

internal object RenderingStorageConverters {
  @TypeConverter
  fun tierToText(tier: RenderingTier): String = when (tier) {
    RenderingTier.Native -> "native"
    RenderingTier.Web -> "web"
  }

  @TypeConverter
  fun textToTier(text: String): RenderingTier = when (text) {
    "native" -> RenderingTier.Native
    "web" -> RenderingTier.Web
    else -> error("Unknown rendering tier $text")
  }

  @TypeConverter
  fun blockKindToText(kind: StoredBlockKind): String = when (kind) {
    StoredBlockKind.Reasoning -> "reasoning"
    StoredBlockKind.Html -> "html"
  }

  @TypeConverter
  fun textToBlockKind(text: String): StoredBlockKind = when (text) {
    "reasoning" -> StoredBlockKind.Reasoning
    "html" -> StoredBlockKind.Html
    else -> error("Unknown block kind $text")
  }
}
