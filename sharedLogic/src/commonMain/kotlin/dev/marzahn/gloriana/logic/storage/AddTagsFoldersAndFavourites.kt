package dev.marzahn.gloriana.logic.storage

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.marzahn.gloriana.logic.characters.KeptCardFields
import dev.marzahn.gloriana.logic.characters.card.CardJsonReader
import dev.marzahn.gloriana.logic.json.decodedOrNull
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.tags.denormalisedTagsText
import dev.marzahn.gloriana.logic.tags.normaliseTagName
import dev.marzahn.gloriana.logic.tags.tagKey
import kotlinx.serialization.json.JsonObject
import kotlin.time.Clock
import kotlin.uuid.Uuid

private const val WITH_REGEX_SETS = 19
private const val WITH_TAGS_FOLDERS_AND_FAVOURITES = 20
private const val COL_ID = 0
private const val COL_KEPT_FIELDS = 1
private const val COL_CARD_JSON = 2
private const val COL_UPDATED_AT = 3
private const val PARAM_1 = 1
private const val PARAM_2 = 2
private const val PARAM_3 = 3
private const val PARAM_4 = 4
private const val PARAM_5 = 5

private class MigratedCharacter(val idBytes: ByteArray, val tags: List<String>, val updatedAt: Long)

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

  private fun migrateKeptCharacterTags(connection: SQLiteConnection) {
    val characters = readCharacters(connection)
    if (characters.isEmpty()) return
    val now = Clock.System.now().toEpochMilliseconds()
    val tagsByKey = linkedMapOf<String, MigratedTag>()
    characters.forEach { character ->
      val attached = linkedMapOf<String, MigratedTag>()
      character.tags.forEach { raw ->
        val trimmed = normaliseTagName(raw)
        if (trimmed.isNotEmpty()) {
          val key = tagKey(trimmed)
          val tag = tagsByKey.getOrPut(key) {
            val id = UuidV7IdFactory.newId()
            val idBytes = id.toByteArray()
            insertTag(connection, idBytes, trimmed, key, now)
            MigratedTag(idBytes, trimmed)
          }
          if (key !in attached) {
            val position = attached.size
            attached[key] = tag
            insertCharacterTag(connection, tag.idBytes, character.idBytes, position, maxOf(now, character.updatedAt))
          }
        }
      }
      if (attached.isNotEmpty()) {
        val text = denormalisedTagsText(attached.values.map { it.name })
        updateCharacterTagsText(connection, character.idBytes, text)
      }
    }
  }

  private fun readCharacters(connection: SQLiteConnection): List<MigratedCharacter> =
    connection.prepare("SELECT id, keptFields, cardJson, updatedAt FROM characters ORDER BY importedAt ASC, id ASC")
      .use { statement ->
        buildList {
          while (statement.step()) {
            val idBytes = statement.getBlob(COL_ID)
            val keptJson = statement.getText(COL_KEPT_FIELDS)
            val cardJson = statement.getText(COL_CARD_JSON)
            val updatedAt = statement.getLong(COL_UPDATED_AT)
            val tags = readKeptTags(keptJson, cardJson)
            if (tags.isNotEmpty()) add(MigratedCharacter(idBytes, tags, updatedAt))
          }
        }
      }

  private fun readKeptTags(keptJson: String, cardJson: String): List<String> =
    StoredJson.decodedOrNull<KeptCardFields>(keptJson)?.tags
      ?: StoredJson.decodedOrNull<JsonObject>(cardJson)?.let { CardJsonReader.keptFields(it).tags }
      ?: emptyList()

  private fun insertTag(connection: SQLiteConnection, id: ByteArray, name: String, key: String, updatedAt: Long) {
    connection.prepare("INSERT INTO tags (id, name, nameKey, updatedAt) VALUES (?, ?, ?, ?)").use { statement ->
      statement.bindBlob(PARAM_1, id)
      statement.bindText(PARAM_2, name)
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
      statement.bindText(PARAM_2, LibraryItemKind.Character.stored)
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
