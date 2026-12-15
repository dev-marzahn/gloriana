package dev.marzahn.gloriana.ui.files

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.files.ExportDestination
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.fileNameBase

private val AnyMimeType = listOf("*/*")

enum class ImageFileType(val extensions: List<String>, val mimeType: String) {
  Png(listOf("png"), "image/png"),
  Jpeg(listOf("jpg", "jpeg"), "image/jpeg"),
  Webp(listOf("webp"), "image/webp"),
  Gif(listOf("gif"), "image/gif"),
}

class FileChoice private constructor(
  val extensions: List<String>,
  val several: Boolean,
  val mimeTypes: List<String>,
) {
  companion object {
    fun byExtension(extensions: List<String>, several: Boolean) = FileChoice(extensions, several, AnyMimeType)

    fun images(several: Boolean) = ImageFileType.entries.let { types ->
      FileChoice(types.flatMap(ImageFileType::extensions), several, types.map(ImageFileType::mimeType))
    }
  }
}

fun interface FilePicker {
  fun pick()
}

fun interface FolderPicker {
  fun pick()
}

enum class SavedFileType(val extension: String, val mimeType: String) {
  Png("png", "image/png"),
  Json("json", "application/json"),
  Jsonl("jsonl", "application/octet-stream"),
  Zip("zip", "application/zip"),
}

class SaveTarget(val destination: ExportDestination, val fileName: String)

fun interface FileSaver {
  fun choose(proposedName: String, type: SavedFileType)
}

fun interface FilePickerFactory {
  @Composable
  fun rememberPicker(choice: FileChoice, onPick: (List<PickedFile>) -> Unit): FilePicker
}

object PlatformFilePickerFactory : FilePickerFactory {
  @Composable
  override fun rememberPicker(choice: FileChoice, onPick: (List<PickedFile>) -> Unit): FilePicker =
    rememberFilePicker(choice, onPick)
}

fun interface FolderPickerFactory {
  @Composable
  fun rememberPicker(onPick: (PickedFolder) -> Unit): FolderPicker
}

object PlatformFolderPickerFactory : FolderPickerFactory {
  @Composable
  override fun rememberPicker(onPick: (PickedFolder) -> Unit): FolderPicker = rememberFolderPicker(onPick)
}

@Composable
expect fun rememberFilePicker(choice: FileChoice, onPick: (List<PickedFile>) -> Unit): FilePicker

@Composable
expect fun rememberFolderPicker(onPick: (PickedFolder) -> Unit): FolderPicker

@Composable
expect fun rememberFileSaver(onChoose: (SaveTarget) -> Unit): FileSaver

fun proposedFileName(name: String, type: SavedFileType): String = "${fileNameBase(name)}.${type.extension}"
