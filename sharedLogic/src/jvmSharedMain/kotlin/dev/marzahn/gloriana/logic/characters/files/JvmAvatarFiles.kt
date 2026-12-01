package dev.marzahn.gloriana.logic.characters.files

import dev.marzahn.gloriana.logic.assets.AssetStaging
import dev.marzahn.gloriana.logic.assets.AssetStore
import dev.marzahn.gloriana.logic.characters.AvatarFiles
import dev.marzahn.gloriana.logic.characters.AvatarPick
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import java.io.BufferedInputStream

private const val SNIFF_LENGTH = 12
private const val WEBP_TAG_OFFSET = 8
private val JPEG_START = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
private val RIFF = "RIFF".toByteArray()
private val WEBP = "WEBP".toByteArray()

private enum class AvatarImageKind(val matches: (ByteArray) -> Boolean) {
  Png({ it.startsWith(PNG_SIGNATURE) }),
  Jpeg({ it.startsWith(JPEG_START) }),
  Gif({ it.startsWith("GIF87a".toByteArray()) || it.startsWith("GIF89a".toByteArray()) }),
  WebP({ it.startsWithWebpHeader() }),
  ;

  companion object {
    fun of(start: ByteArray): AvatarImageKind? = entries.firstOrNull { it.matches(start) }
  }
}

private fun ByteArray.startsWithWebpHeader() =
  size >= SNIFF_LENGTH && startsWith(RIFF) && copyOfRange(WEBP_TAG_OFFSET, SNIFF_LENGTH).contentEquals(WEBP)

internal class JvmAvatarFiles(private val store: AssetStore) : AvatarFiles {
  override fun store(file: PickedFile): AvatarPick = when (val opened = file.open()) {
    OpenedFile.Unavailable -> AvatarPick.CantBeOpened
    is OpenedFile.Opened -> {
      val staging = Staging(store)
      var pick: AvatarPick = AvatarPick.Failed
      try {
        pick = opened.source.asSourceStream().buffered().use { input -> readable { stored(input, staging) } }
        pick
      } finally {
        if (pick !is AvatarPick.Picked) staging.discardAll()
      }
    }
  }

  private fun stored(input: BufferedInputStream, staging: Staging): AvatarPick {
    input.mark(SNIFF_LENGTH)
    val kind = AvatarImageKind.of(input.readUpTo(SNIFF_LENGTH)) ?: return AvatarPick.NotAnImage
    input.reset()
    val staged = staging.file { avatar -> copy(kind, input, avatar) }
    staging.keep(listOf(staged)).commit()
    return AvatarPick.Picked(staged.hash)
  }

  private fun copy(kind: AvatarImageKind, input: BufferedInputStream, avatar: AssetStaging) {
    when (kind) {
      AvatarImageKind.Png -> PngChunkReader(input).copyWithoutCards(avatar).copyTo(avatar)
      else -> input.copyTo(avatar)
    }
  }

  private fun readable(read: () -> AvatarPick): AvatarPick = try {
    read()
  } catch (_: SourceReadException) {
    AvatarPick.CantBeOpened
  } catch (_: DamagedFile) {
    AvatarPick.NotAnImage
  }
}
