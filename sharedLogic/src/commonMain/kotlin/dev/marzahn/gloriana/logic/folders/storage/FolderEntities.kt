package dev.marzahn.gloriana.logic.folders.storage

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.storage.EntityType
import kotlin.uuid.Uuid

internal const val FOLDERS_TABLE = "folders"

internal val FoldersEntityType = EntityType(FOLDERS_TABLE)

@Entity(
  tableName = FOLDERS_TABLE,
  foreignKeys = [ForeignKey(entity = FolderEntity::class, parentColumns = ["id"], childColumns = ["parentId"])],
  indices = [Index("parentId"), Index("itemKind", "parentId")],
)
internal data class FolderEntity(
  @PrimaryKey val id: Uuid,
  val itemKind: LibraryItemKind,
  val name: String,
  val parentId: Uuid?,
  val updatedAt: Long,
) {
  fun toFolder(): Folder = Folder(id, itemKind, name, parentId)
}
