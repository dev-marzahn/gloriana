package dev.marzahn.gloriana.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import dev.marzahn.gloriana.logic.bulkimport.DesktopPickedFolder
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.characters.DesktopExportDestination
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileFilter

private class ExtensionsFilter(private val extensions: List<String>) : FileFilter() {
  override fun accept(file: File): Boolean =
    file.isDirectory || (file.nameWithoutExtension.isNotEmpty() && hasListedExtension(file))

  private fun hasListedExtension(file: File): Boolean =
    extensions.any { it.equals(file.extension, ignoreCase = true) }

  override fun getDescription(): String = extensions.joinToString { ".$it" }
}

@Composable
actual fun rememberFilePicker(choice: FileChoice, onPick: (List<PickedFile>) -> Unit): FilePicker {
  val latest by rememberUpdatedState(onPick)
  return remember(choice) {
    FilePicker {
      val chooser = JFileChooser().apply {
        isMultiSelectionEnabled = choice.several
        fileFilter = ExtensionsFilter(choice.extensions)
        isAcceptAllFileFilterUsed = true
      }
      if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        val files = if (choice.several) chooser.selectedFiles.toList() else listOf(chooser.selectedFile)
        latest(files.map { DesktopPickedFile(it.toPath()) })
      }
    }
  }
}

@Composable
actual fun rememberFolderPicker(onPick: (PickedFolder) -> Unit): FolderPicker {
  val latest by rememberUpdatedState(onPick)
  return remember {
    FolderPicker {
      val chooser = JFileChooser().apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isAcceptAllFileFilterUsed = false
      }
      if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile?.let { latest(DesktopPickedFolder(it.toPath())) }
      }
    }
  }
}

@Composable
actual fun rememberFileSaver(onChoose: (SaveTarget) -> Unit): FileSaver {
  val latest by rememberUpdatedState(onChoose)
  return remember {
    FileSaver { proposedName, _ ->
      val dialog = FileDialog(null as Frame?, null, FileDialog.SAVE).apply { file = proposedName }
      dialog.isVisible = true
      val name = dialog.file
      val directory = dialog.directory
      if (name != null && directory != null) {
        latest(SaveTarget(DesktopExportDestination(File(directory, name).toPath()), name))
      }
    }
  }
}
