package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

class DesktopPickedFolder(private val root: Path) : PickedFolder {
  override val name: String = root.fileName?.toString().orEmpty().ifEmpty { root.toString() }

  override fun listFiles(): ListedFolder =
    if (!Files.isDirectory(root) || !Files.isReadable(root)) {
      ListedFolder.Unavailable
    } else {
      walkDirectory()
    }

  private fun walkDirectory(): ListedFolder {
    val collected = mutableListOf<FolderFile>()
    val unreadableSubfolders = mutableListOf<String>()
    val pending = ArrayDeque<Path>()
    pending.add(root)
    var rootListed = false

    while (pending.isNotEmpty()) {
      val dir = pending.removeFirst()
      val children = listChildren(dir)
      if (children == null) {
        if (!rootListed) return ListedFolder.Unavailable
        unreadableSubfolders += root.relativize(dir).toString().replace('\\', '/')
        continue
      }
      rootListed = true
      for (candidate in children) {
        when {
          Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS) -> pending.add(candidate)
          Files.isRegularFile(candidate) -> {
            val relative = root.relativize(candidate).toString().replace('\\', '/')
            collected += FolderFile(relative, DesktopPickedFile(candidate))
          }
        }
      }
    }
    return ListedFolder.Listed(
      files = collected.sortedBy { it.relativePath },
      unreadableSubfolders = unreadableSubfolders.sorted(),
    )
  }

  private fun listChildren(dir: Path): List<Path>? = try {
    Files.list(dir).use { stream -> stream.iterator().asSequence().toList() }
  } catch (_: IOException) {
    null
  } catch (_: SecurityException) {
    null
  }
}
