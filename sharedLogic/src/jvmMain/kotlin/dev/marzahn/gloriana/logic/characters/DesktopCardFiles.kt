package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.characters.files.asByteSink
import dev.marzahn.gloriana.logic.characters.files.asByteSource
import dev.marzahn.gloriana.logic.files.ByteSink
import dev.marzahn.gloriana.logic.files.ExportContentFailure
import dev.marzahn.gloriana.logic.files.ExportDestination
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.files.ExportWrite
import dev.marzahn.gloriana.logic.files.FileChannelByteSource
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.OpenedSeekableFile
import dev.marzahn.gloriana.logic.files.SeekablePickedFile
import dev.marzahn.gloriana.logic.files.toExportFailure
import dev.marzahn.gloriana.logic.storage.writeAtomically
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

class DesktopPickedFile(private val path: Path) : SeekablePickedFile {
  override val name: String = path.fileName.toString()

  override fun open(): OpenedFile = try {
    OpenedFile.Opened(Files.newInputStream(path).asByteSource())
  } catch (_: IOException) {
    OpenedFile.Unavailable
  }

  override fun openSeekable(): OpenedSeekableFile = try {
    val channel = FileChannel.open(path, StandardOpenOption.READ)
    try {
      OpenedSeekableFile.Opened(FileChannelByteSource(channel, channel.size()))
    } catch (error: IOException) {
      fallingBackTo(Unit, channel::close)
      throw error
    }
  } catch (_: IOException) {
    OpenedSeekableFile.Unavailable
  }
}

class DesktopExportDestination(private val path: Path) : ExportDestination {
  override fun write(content: (ByteSink) -> Unit): ExportWrite {
    return try {
      path.writeAtomically { content(it.asByteSink()) }
      ExportWrite.Written
    } catch (error: IOException) {
      error.asFailure()
    } catch (failure: ExportContentFailure) {
      ExportWrite.Failed(ExportProblem(failure.reason, incompleteFileLeft = false))
    }
  }

  private fun IOException.asFailure() = ExportWrite.Failed(
    ExportProblem(reason = toExportFailure(), incompleteFileLeft = false),
  )
}
