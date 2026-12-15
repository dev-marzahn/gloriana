package dev.marzahn.gloriana.logic.bulkimport

import android.provider.DocumentsContract
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AndroidPickedFolderTest {
  @Test
  fun unlistableSubfolderIsReportedWhileOtherFilesAreListed() {
    val folder = AndroidPickedFolder(
      rootIdProvider = { "root" },
      displayNameProvider = { "MyCards" },
      childrenQuery = { parentId ->
        when (parentId) {
          "root" -> listOf(
            ChildDocument("c1", "mara.png", "image/png"),
            ChildDocument("dir-locked", "locked", DocumentsContract.Document.MIME_TYPE_DIR),
            ChildDocument("dir-ok", "nested", DocumentsContract.Document.MIME_TYPE_DIR),
          )
          "dir-locked" -> null
          "dir-ok" -> listOf(ChildDocument("c2", "lore.json", "application/json"))
          else -> null
        }
      },
      fileFactory = { id ->
        object : PickedFile {
          override val name: String = id
          override fun open(): OpenedFile = OpenedFile.Unavailable
        }
      },
    )

    val listed = assertIs<ListedFolder.Listed>(folder.listFiles())
    assertEquals(listOf("mara.png", "nested/lore.json"), listed.files.map { it.relativePath })
    assertEquals(listOf("locked"), listed.unreadableSubfolders)
  }

  @Test
  fun unlistableRootReturnsUnavailable() {
    val folder = AndroidPickedFolder(
      rootIdProvider = { "root" },
      displayNameProvider = { "Gone" },
      childrenQuery = { null },
      fileFactory = { id ->
        object : PickedFile {
          override val name: String = id
          override fun open(): OpenedFile = OpenedFile.Unavailable
        }
      },
    )

    assertEquals(ListedFolder.Unavailable, folder.listFiles())
  }
}
