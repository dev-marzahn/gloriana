package dev.marzahn.gloriana.logic.characters.files

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.assets.AssetStore
import dev.marzahn.gloriana.logic.assets.StorageFullException
import dev.marzahn.gloriana.logic.assets.StoreIoException
import dev.marzahn.gloriana.logic.assets.storeIo
import dev.marzahn.gloriana.logic.characters.CardFileRead
import dev.marzahn.gloriana.logic.characters.CardReader
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.ImportedCard
import dev.marzahn.gloriana.logic.characters.SizeLimit
import dev.marzahn.gloriana.logic.characters.card.CardJsonRead
import dev.marzahn.gloriana.logic.characters.card.ParsedCard
import dev.marzahn.gloriana.logic.files.EntryLargerThanDeclared
import dev.marzahn.gloriana.logic.files.JSON_FILE_LIMIT_BYTES
import dev.marzahn.gloriana.logic.files.LimitedRead
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.files.readWithin
import java.io.BufferedInputStream
import java.io.IOException
import java.nio.file.Files

private const val SNIFF_LENGTH = 64

private enum class FileKind(val unreadable: ImportFailure) {
  Png(ImportFailure.Damaged(DamagedAs.Png)),
  Zip(ImportFailure.Damaged(DamagedAs.Zip)),
  Json(ImportFailure.Damaged(DamagedAs.Json)),
  Other(ImportFailure.NotACharacterCard),
}
private val ZIP_MAGIC = listOf(byteArrayOf(0x50, 0x4B, 0x03, 0x04), byteArrayOf(0x50, 0x4B, 0x05, 0x06))

internal class JvmCardReader(
  private val store: AssetStore,
  private val problemLog: ProblemLog,
) : CardReader {
  override fun read(file: PickedFile): CardFileRead = when (val opened = file.open()) {
    OpenedFile.Unavailable -> CardFileRead.Failed(ImportFailure.CantBeOpened)
    is OpenedFile.Opened -> withStaging(store) { staging ->
      opened.source.asSourceStream().buffered().use { input -> readGuarded(file.name, input, staging) }
    }
  }

  override fun readWithCardJson(cardJson: ByteArray, avatarFile: PickedFile?): CardFileRead =
    CardJsonAvatarReader(store, ::sniff, problemLog).read(cardJson, avatarFile)

  private fun readGuarded(name: String, input: BufferedInputStream, staging: Staging): CardFileRead =
    guarded(unreadable = ImportFailure.NotACharacterCard) {
      val kind = sniff(input)
      guarded(kind.unreadable) { readKind(kind, name, input, staging) }
    }

  private fun guarded(unreadable: ImportFailure, read: () -> CardFileRead): CardFileRead =
    guardedCardRead(unreadable, problemLog, CardFileRead::Failed, read)

  private fun sniff(input: BufferedInputStream): FileKind {
    input.mark(SNIFF_LENGTH)
    val start = input.readUpTo(SNIFF_LENGTH)
    input.reset()
    return when {
      start.startsWith(PNG_SIGNATURE) -> FileKind.Png
      ZIP_MAGIC.any { start.startsWith(it) } -> FileKind.Zip
      CardJson.startsLikeJson(start) -> FileKind.Json
      else -> FileKind.Other
    }
  }

  private fun readKind(kind: FileKind, name: String, input: BufferedInputStream, staging: Staging) = when (kind) {
    FileKind.Png -> PngCardReader(staging).read(input)
    FileKind.Zip -> store.withTemporaryFile { zip ->
      storeIo { Files.newOutputStream(zip).use { input.copyTo(it) } }
      CharxReader(staging).read(name, zip)
    }
    FileKind.Json -> readJson(input)
    FileKind.Other -> CardFileRead.Failed(ImportFailure.NotACharacterCard)
  }

  private fun readJson(input: BufferedInputStream): CardFileRead =
    when (val read = readWithin(JSON_FILE_LIMIT_BYTES, input::read)) {
      LimitedRead.TooLarge -> CardFileRead.Failed(ImportFailure.TooLarge(SizeLimit.CardJson))
      is LimitedRead.Read -> cardFromJson(read.bytes)
    }

  private fun cardFromJson(bytes: ByteArray): CardFileRead = when (val card = CardJson.read(bytes)) {
    is CardJsonRead.Card -> CardFileRead.Card(
      ImportedCard.JsonOnly(card.card, card.card.assets.map { it.toAsset(stored = null) }),
    )
    CardJsonRead.Damaged -> CardFileRead.Failed(ImportFailure.Damaged(DamagedAs.Json))
    CardJsonRead.NotACard -> CardFileRead.Failed(ImportFailure.NotACharacterCard)
  }
}

internal fun ByteArray.startsWith(prefix: ByteArray) =
  size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

private fun withStaging(store: AssetStore, read: (Staging) -> CardFileRead): CardFileRead {
  val staging = Staging(store)
  var result: CardFileRead? = null
  return try {
    read(staging).also { result = it }
  } finally {
    if (result !is CardFileRead.Card) staging.discardAll()
  }
}

@Suppress("TooGenericExceptionCaught")
private fun <T> guardedCardRead(
  unreadable: ImportFailure,
  problemLog: ProblemLog,
  onFailure: (ImportFailure) -> T,
  read: () -> T,
): T = try {
  read()
} catch (_: SourceReadException) {
  onFailure(ImportFailure.CantBeOpened)
} catch (_: StorageFullException) {
  onFailure(ImportFailure.StorageFull)
} catch (_: StoreIoException) {
  onFailure(ImportFailure.CouldNotSave)
} catch (_: EntryLargerThanDeclared) {
  onFailure(ImportFailure.Unsafe)
} catch (_: DamagedFile) {
  onFailure(unreadable)
} catch (_: IOException) {
  onFailure(unreadable)
} catch (error: RuntimeException) {
  problemLog.record("unexpected card read failure", error)
  onFailure(unreadable)
}

private class CardJsonAvatarReader(
  private val store: AssetStore,
  private val sniff: (BufferedInputStream) -> FileKind,
  private val problemLog: ProblemLog,
) {
  fun read(cardJson: ByteArray, avatarFile: PickedFile?): CardFileRead = when (val card = CardJson.read(cardJson)) {
    is CardJsonRead.Card -> if (avatarFile == null) {
      jsonOnly(card.card)
    } else {
      readWithAvatarFile(card.card, avatarFile)
    }
    CardJsonRead.Damaged -> CardFileRead.Failed(ImportFailure.Damaged(DamagedAs.Json))
    CardJsonRead.NotACard -> CardFileRead.Failed(ImportFailure.NotACharacterCard)
  }

  private fun jsonOnly(base: ParsedCard): CardFileRead =
    CardFileRead.Card(ImportedCard.JsonOnly(base, base.assets.map { it.toAsset(stored = null) }))

  private fun readWithAvatarFile(base: ParsedCard, avatarFile: PickedFile): CardFileRead =
    when (val opened = avatarFile.open()) {
      OpenedFile.Unavailable -> jsonOnly(base)
      is OpenedFile.Opened -> withStaging(store) { staging ->
        opened.source.asSourceStream().buffered().use { input ->
          readAvatarStream(base, avatarFile, input, staging)
        }
      }
    }

  private fun readAvatarStream(
    base: ParsedCard,
    avatarFile: PickedFile,
    input: BufferedInputStream,
    staging: Staging,
  ): CardFileRead = when (val kind = sniff(input)) {
    FileKind.Png -> mergePngAvatar(base, avatarFile, input, staging, kind)
    else -> guardedCardRead(ImportFailure.CouldNotSave, problemLog, CardFileRead::Failed) {
      stageStreamAvatar(base, input, staging)
    }
  }

  private fun mergePngAvatar(
    base: ParsedCard,
    avatarFile: PickedFile,
    input: BufferedInputStream,
    staging: Staging,
    kind: FileKind,
  ): CardFileRead {
    val png = guardedCardRead(kind.unreadable, problemLog, PngCardRead::Failed) {
      PngCardReader(staging).readPng(input)
    }
    return when (png) {
      is PngCardRead.Card -> CardFileRead.Card(png.card.withOverlay(base))
      is PngCardRead.Failed -> when {
        png.reason == ImportFailure.NotACharacterCard -> {
          staging.discardAll()
          stagePlainAvatar(base, avatarFile)
        }
        png.reason.isStorageError() -> CardFileRead.Failed(png.reason)
        else -> {
          staging.discardAll()
          jsonOnly(base)
        }
      }
    }
  }

  private fun stagePlainAvatar(base: ParsedCard, avatarFile: PickedFile): CardFileRead =
    when (val reopened = avatarFile.open()) {
      OpenedFile.Unavailable -> jsonOnly(base)
      is OpenedFile.Opened -> withStaging(store) { staging ->
        reopened.source.asSourceStream().buffered().use { input ->
          guardedCardRead(ImportFailure.CouldNotSave, problemLog, CardFileRead::Failed) {
            stageStreamAvatar(base, input, staging)
          }
        }
      }
    }

  private fun stageStreamAvatar(base: ParsedCard, input: BufferedInputStream, staging: Staging): CardFileRead {
    val avatar = staging.file { out -> input.copyTo(out) }
    return CardFileRead.Card(
      ImportedCard.WithFiles(
        parsed = base,
        avatar = avatar.hash,
        assets = base.assets.map { it.toAsset(stored = null) },
        staged = staging.keep(listOf(avatar)),
      ),
    )
  }
}

private fun ImportFailure.isStorageError(): Boolean =
  this == ImportFailure.StorageFull || this == ImportFailure.CouldNotSave
