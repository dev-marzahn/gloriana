package dev.marzahn.gloriana.logic.bulkimport

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.characters.AndroidPickedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import java.io.FileNotFoundException

private val CHILD_PROJECTION = arrayOf(
  DocumentsContract.Document.COLUMN_DOCUMENT_ID,
  DocumentsContract.Document.COLUMN_DISPLAY_NAME,
  DocumentsContract.Document.COLUMN_MIME_TYPE,
)

class AndroidPickedFolder internal constructor(
  private val rootIdProvider: () -> String?,
  private val displayNameProvider: () -> String?,
  private val childrenQuery: (String) -> List<ChildDocument>?,
  private val fileFactory: (String) -> PickedFile,
) : PickedFolder {
  constructor(resolver: ContentResolver, treeUri: Uri) : this(
    rootIdProvider = {
      try {
        DocumentsContract.getTreeDocumentId(treeUri)
      } catch (_: IllegalArgumentException) {
        null
      }
    },
    displayNameProvider = { resolveDisplayName(resolver, treeUri) ?: treeUri.lastPathSegment.orEmpty() },
    childrenQuery = { parentId ->
      queryChildren(resolver, DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId))
    },
    fileFactory = { documentId ->
      AndroidPickedFile(resolver, DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId))
    },
  )

  override val name: String by lazy { displayNameProvider().orEmpty() }

  override fun listFiles(): ListedFolder {
    val rootDocumentId = rootIdProvider() ?: return ListedFolder.Unavailable
    return walkTree(rootDocumentId)
  }

  private fun walkTree(rootDocumentId: String): ListedFolder {
    val collected = mutableListOf<FolderFile>()
    val unreadableSubfolders = mutableListOf<String>()
    val visited = mutableSetOf(rootDocumentId)
    val pending = ArrayDeque<Pair<String, String>>()
    pending.add(rootDocumentId to "")
    var rootListed = false

    while (pending.isNotEmpty()) {
      val (parentId, prefix) = pending.removeFirst()
      val rows = childrenQuery(parentId)
      if (rows == null) {
        if (!rootListed) return ListedFolder.Unavailable
        unreadableSubfolders += prefix
        continue
      }
      rootListed = true
      for (child in rows) {
        val relativePath = if (prefix.isEmpty()) child.displayName else "$prefix/${child.displayName}"
        if (child.mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
          if (visited.add(child.documentId)) {
            pending.add(child.documentId to relativePath)
          }
        } else {
          collected += FolderFile(relativePath, fileFactory(child.documentId))
        }
      }
    }
    return ListedFolder.Listed(
      files = collected.sortedBy { it.relativePath },
      unreadableSubfolders = unreadableSubfolders.sorted(),
    )
  }
}

internal class ChildDocument(
  val documentId: String,
  val displayName: String,
  val mimeType: String,
)

private fun queryChildren(resolver: ContentResolver, childrenUri: Uri): List<ChildDocument>? = try {
  resolver.query(childrenUri, CHILD_PROJECTION, null, null, null)?.use { cursor ->
    buildList {
      while (cursor.moveToNext()) {
        val id = cursor.getString(0) ?: continue
        val displayName = cursor.getString(1)?.takeIf { it.isNotEmpty() } ?: id
        val mimeType = cursor.getString(2).orEmpty()
        add(ChildDocument(id, displayName, mimeType))
      }
    }
  }
} catch (_: SecurityException) {
  null
} catch (_: IllegalArgumentException) {
  null
} catch (_: FileNotFoundException) {
  null
}

private fun resolveDisplayName(resolver: ContentResolver, treeUri: Uri): String? = fallingBackTo(null) {
  val rootId = DocumentsContract.getTreeDocumentId(treeUri)
  val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
  resolver.query(rootUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
    if (cursor.moveToFirst()) cursor.getString(0) else null
  }
}
