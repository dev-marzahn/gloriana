package dev.marzahn.gloriana.android.smoke

import android.content.res.AssetManager
import dev.marzahn.gloriana.logic.bulkimport.FolderFile
import dev.marzahn.gloriana.logic.bulkimport.ListedFolder
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.files.InMemoryPickedFile
import dev.marzahn.gloriana.logic.files.PickedFile

internal class AssetFolder(private val assets: AssetManager, override val name: String) : PickedFolder {
  override fun listFiles(): ListedFolder =
    ListedFolder.Listed(pathsUnder(name).map { FolderFile(it.removePrefix("$name/"), assets.pickedFile(it)) })

  private fun pathsUnder(path: String): List<String> {
    val children = assets.list(path).orEmpty()
    return if (children.isEmpty()) listOf(path) else children.flatMap { pathsUnder("$path/$it") }
  }
}

internal fun AssetManager.pickedFile(path: String): PickedFile =
  InMemoryPickedFile(path.substringAfterLast('/'), open(path).use { it.readBytes() })
