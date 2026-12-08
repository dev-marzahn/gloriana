package dev.marzahn.gloriana.logic.characters

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.files.asByteSink
import dev.marzahn.gloriana.logic.characters.files.asByteSource
import dev.marzahn.gloriana.logic.files.ByteSink
import dev.marzahn.gloriana.logic.files.ExportContentFailure
import dev.marzahn.gloriana.logic.files.ExportDestination
import dev.marzahn.gloriana.logic.files.ExportFailure
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.files.ExportWrite
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.OpenedSeekableFile
import dev.marzahn.gloriana.logic.files.SeekableByteSource
import dev.marzahn.gloriana.logic.files.SeekablePickedFile
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

class AndroidPickedFile(private val resolver: ContentResolver, private val uri: Uri) : SeekablePickedFile {
  override val name: String by lazy { displayName() ?: uri.lastPathSegment.orEmpty() }

  override fun open(): OpenedFile {
    val input = try {
      resolver.openInputStream(uri)
    } catch (_: FileNotFoundException) {
      null
    } catch (_: SecurityException) {
      null
    }
    return input?.let { OpenedFile.Opened(it.asByteSource()) } ?: OpenedFile.Unavailable
  }

  override fun openSeekable(): OpenedSeekableFile {
    val descriptor = try {
      resolver.openFileDescriptor(uri, "r")
    } catch (_: FileNotFoundException) {
      null
    } catch (_: SecurityException) {
      null
    }
    return descriptor?.let(::openSeekableChannel) ?: OpenedSeekableFile.Unavailable
  }

  private fun openSeekableChannel(descriptor: ParcelFileDescriptor): OpenedSeekableFile {
    val statSize = descriptor.statSize
    val seekable = statSize >= 0 && isSeekable(descriptor)
    return if (!seekable) {
      runCatching { descriptor.close() }
      OpenedSeekableFile.Unsupported
    } else {
      val stream = FileInputStream(descriptor.fileDescriptor)
      OpenedSeekableFile.Opened(AndroidSeekableByteSource(descriptor, stream, stream.channel, statSize))
    }
  }

  private fun isSeekable(descriptor: ParcelFileDescriptor): Boolean = try {
    Os.lseek(descriptor.fileDescriptor, 0L, OsConstants.SEEK_CUR) >= 0L
  } catch (_: ErrnoException) {
    false
  }

  private fun displayName(): String? = runCatching {
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) cursor.getString(0) else null
    }
  }.getOrNull()
}

private class AndroidSeekableByteSource(
  private val descriptor: ParcelFileDescriptor,
  private val stream: FileInputStream,
  private val channel: FileChannel,
  override val size: Long,
) : SeekableByteSource {
  override fun readAt(position: Long, into: ByteArray, offset: Int, length: Int): Int =
    channel.read(ByteBuffer.wrap(into, offset, length), position)

  override fun close() = closeQuietly(stream, descriptor)
}

private fun closeQuietly(stream: FileInputStream, descriptor: ParcelFileDescriptor) {
  runCatching { stream.close() }
  runCatching { descriptor.close() }
}

class AndroidExportDestination(private val resolver: ContentResolver, private val uri: Uri) : ExportDestination {
  override fun write(content: (ByteSink) -> Unit): ExportWrite = try {
    val output = resolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException(uri.toString())
    output.use { content(it.asByteSink()) }
    ExportWrite.Written
  } catch (error: IOException) {
    failed(if (error.isStorageFull()) ExportFailure.StorageFull else ExportFailure.CantWrite)
  } catch (_: SecurityException) {
    failed(ExportFailure.CantWrite)
  } catch (failure: ExportContentFailure) {
    failed(failure.reason)
  }

  private fun failed(reason: ExportFailure) =
    ExportWrite.Failed(ExportProblem(reason, incompleteFileLeft = !deleteIncompleteFile()))

  private fun deleteIncompleteFile(): Boolean =
    runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)
}
