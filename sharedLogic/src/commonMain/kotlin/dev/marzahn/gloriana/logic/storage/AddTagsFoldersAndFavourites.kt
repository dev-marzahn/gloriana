package dev.marzahn.gloriana.logic.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val WITH_REGEX_SETS = 19
private const val WITH_TAGS_FOLDERS_AND_FAVOURITES = 20
private const val CHARACTER_ITEM_KIND = "character"
private const val COL_CHARACTER_ID = 0
private const val COL_UPDATED_AT = 1
private const val COL_RAW_NAME = 2
private const val PARAM_1 = 1
private const val PARAM_2 = 2
private const val PARAM_3 = 3
private const val PARAM_4 = 4
private const val PARAM_5 = 5

private const val KEPT_TAGS_SQL = """
  WITH
    stored AS (
      SELECT id, importedAt, updatedAt,
        CASE WHEN json_valid(keptFields, 2) THEN keptFields ELSE 'null' END AS kept,
        CASE WHEN json_valid(cardJson, 2) THEN cardJson ELSE 'null' END AS card
      FROM characters
    ),
    tagged AS (
      SELECT id, importedAt, updatedAt,
        CASE
          WHEN json_type(kept) = 'object'
            AND coalesce(json_type(kept, '$.tags'), 'array') = 'array'
            AND NOT EXISTS (SELECT 1 FROM json_each(kept, '$.tags') WHERE type <> 'text')
            THEN kept -> '$.tags'
          WHEN coalesce(json_type(card, '$.spec'), 'null') <> 'null' AND json_type(card, '$.data.name') = 'text'
            THEN card -> '$.data.tags'
          ELSE card -> '$.tags'
        END AS tags
      FROM stored
    )
  SELECT tagged.id, tagged.updatedAt, tag.value
  FROM tagged JOIN json_each(tagged.tags) AS tag
  WHERE json_type(tagged.tags) = 'array' AND tag.type = 'text'
  ORDER BY tagged.importedAt, tagged.id, tag.key
"""

private class KeptTag(val characterId: Uuid, val characterUpdatedAt: Long, val rawName: String)

private class MigratedTag(val idBytes: ByteArray, val name: String)

internal object AddTagsFoldersAndFavourites : Migration(WITH_REGEX_SETS, WITH_TAGS_FOLDERS_AND_FAVOURITES) {
  private val schemaStatements = listOf(
    "CREATE TABLE IF NOT EXISTS `tags` (`id` BLOB NOT NULL, `name` TEXT NOT NULL, `nameKey` TEXT NOT NULL, " +
      "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_tags_nameKey` ON `tags` (`nameKey`)",
    "CREATE TABLE IF NOT EXISTS `item_tags` (`tagId` BLOB NOT NULL, `itemKind` TEXT NOT NULL, " +
      "`itemId` BLOB NOT NULL, `position` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
      "PRIMARY KEY(`tagId`, `itemId`), " +
      "FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE INDEX IF NOT EXISTS `index_item_tags_itemId` ON `item_tags` (`itemId`)",
    "CREATE INDEX IF NOT EXISTS `index_item_tags_itemKind_itemId` ON `item_tags` (`itemKind`, `itemId`)",
    "CREATE TABLE IF NOT EXISTS `folders` (`id` BLOB NOT NULL, `itemKind` TEXT NOT NULL, `name` TEXT NOT NULL, " +
      "`parentId` BLOB, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
      "FOREIGN KEY(`parentId`) REFERENCES `folders`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
    "CREATE INDEX IF NOT EXISTS `index_folders_parentId` ON `folders` (`parentId`)",
    "CREATE INDEX IF NOT EXISTS `index_folders_itemKind_parentId` ON `folders` (`itemKind`, `parentId`)",
    "ALTER TABLE `characters` ADD COLUMN `folderId` BLOB",
    "ALTER TABLE `characters` ADD COLUMN `favourite` INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE `characters` ADD COLUMN `tagsText` TEXT NOT NULL DEFAULT ''",
    "CREATE INDEX IF NOT EXISTS `index_characters_folderId` ON `characters` (`folderId`)",
    "CREATE INDEX IF NOT EXISTS `index_characters_favourite` ON `characters` (`favourite`)",
    "ALTER TABLE `personas` ADD COLUMN `folderId` BLOB",
    "ALTER TABLE `personas` ADD COLUMN `favourite` INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE `personas` ADD COLUMN `tagsText` TEXT NOT NULL DEFAULT ''",
    "CREATE INDEX IF NOT EXISTS `index_personas_folderId` ON `personas` (`folderId`)",
    "CREATE INDEX IF NOT EXISTS `index_personas_favourite` ON `personas` (`favourite`)",
    "ALTER TABLE `lorebooks` ADD COLUMN `folderId` BLOB",
    "ALTER TABLE `lorebooks` ADD COLUMN `favourite` INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE `lorebooks` ADD COLUMN `tagsText` TEXT NOT NULL DEFAULT ''",
    "CREATE INDEX IF NOT EXISTS `index_lorebooks_folderId` ON `lorebooks` (`folderId`)",
    "CREATE INDEX IF NOT EXISTS `index_lorebooks_favourite` ON `lorebooks` (`favourite`)",
    "ALTER TABLE `presets` ADD COLUMN `folderId` BLOB",
    "CREATE INDEX IF NOT EXISTS `index_presets_folderId` ON `presets` (`folderId`)",
  )

  override fun migrate(connection: SQLiteConnection) {
    schemaStatements.forEach(connection::execSQL)
    migrateKeptCharacterTags(connection)
  }

  @OptIn(ExperimentalUuidApi::class)
  private fun migrateKeptCharacterTags(connection: SQLiteConnection) {
    val now = Clock.System.now().toEpochMilliseconds()
    val tagsByKey = linkedMapOf<String, MigratedTag>()
    keptTags(connection).groupBy { it.characterId }.forEach { (characterId, keptTags) ->
      val attached = linkedMapOf<String, MigratedTag>()
      keptTags.forEach { kept ->
        val name = kept.rawName.trim()
        val key = name.lowercase()
        if (name.isNotEmpty() && key !in attached) {
          val tag = tagsByKey.getOrPut(key) {
            MigratedTag(Uuid.generateV7().toByteArray(), name).also { insertTag(connection, it, key, now) }
          }
          val updatedAt = maxOf(now, kept.characterUpdatedAt)
          insertCharacterTag(connection, tag.idBytes, characterId.toByteArray(), position = attached.size, updatedAt)
          attached[key] = tag
        }
      }
      if (attached.isNotEmpty()) {
        val tagsText = attached.values.map { it.name }.sortedBy { it.lowercase() }.joinToString(" ")
        updateCharacterTagsText(connection, characterId.toByteArray(), tagsText)
      }
    }
  }

  private fun keptTags(connection: SQLiteConnection): List<KeptTag> =
    connection.prepare(KEPT_TAGS_SQL).use { statement ->
      buildList {
        while (statement.step()) {
          add(
            KeptTag(
              characterId = Uuid.fromByteArray(statement.getBlob(COL_CHARACTER_ID)),
              characterUpdatedAt = statement.getLong(COL_UPDATED_AT),
              rawName = statement.getText(COL_RAW_NAME),
            ),
          )
        }
      }
    }

  private fun insertTag(connection: SQLiteConnection, tag: MigratedTag, key: String, updatedAt: Long) {
    connection.prepare("INSERT INTO tags (id, name, nameKey, updatedAt) VALUES (?, ?, ?, ?)").use { statement ->
      statement.bindBlob(PARAM_1, tag.idBytes)
      statement.bindText(PARAM_2, tag.name)
      statement.bindText(PARAM_3, key)
      statement.bindLong(PARAM_4, updatedAt)
      statement.step()
    }
  }

  private fun insertCharacterTag(
    connection: SQLiteConnection,
    tagId: ByteArray,
    characterId: ByteArray,
    position: Int,
    updatedAt: Long,
  ) {
    val sql = "INSERT INTO item_tags (tagId, itemKind, itemId, position, updatedAt) VALUES (?, ?, ?, ?, ?)"
    connection.prepare(sql).use { statement ->
      statement.bindBlob(PARAM_1, tagId)
      statement.bindText(PARAM_2, CHARACTER_ITEM_KIND)
      statement.bindBlob(PARAM_3, characterId)
      statement.bindInt(PARAM_4, position)
      statement.bindLong(PARAM_5, updatedAt)
      statement.step()
    }
  }

  private fun updateCharacterTagsText(connection: SQLiteConnection, characterId: ByteArray, tagsText: String) {
    connection.prepare("UPDATE characters SET tagsText = ? WHERE id = ?").use { statement ->
      statement.bindText(PARAM_1, tagsText)
      statement.bindBlob(PARAM_2, characterId)
      statement.step()
    }
  }
}
