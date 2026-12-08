package dev.marzahn.gloriana.logic.characters.files

import dev.marzahn.gloriana.logic.assets.StagedAsset
import dev.marzahn.gloriana.logic.characters.CardFileRead
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.ImportedCard
import dev.marzahn.gloriana.logic.characters.SizeLimit
import dev.marzahn.gloriana.logic.characters.card.CardAssetEntry
import dev.marzahn.gloriana.logic.characters.card.CardJsonRead
import dev.marzahn.gloriana.logic.characters.card.ParsedCard
import dev.marzahn.gloriana.logic.files.JSON_FILE_LIMIT_BYTES
import dev.marzahn.gloriana.logic.files.ZipArchive
import dev.marzahn.gloriana.logic.files.ZipEntryInfo
import dev.marzahn.gloriana.logic.files.ZipPath
import dev.marzahn.gloriana.logic.files.expandsTooMuch
import java.nio.file.Path

private const val CARD_ENTRY = "card.json"
private const val CHARX_EXTENSION = ".charx"
private const val EMBEDDED_URI_PREFIX = "embeded://"
private const val MAIN_ICON_NAME = "main"

internal class CharxReader(private val staging: Staging) {
  fun read(fileName: String, zipFile: Path): CardFileRead = ZipArchive.open(zipFile).use { zip ->
    when (val checked = ZipCheck.check(zip.entries)) {
      is ZipCheck.Refused -> CardFileRead.Failed(checked.reason)
      is ZipCheck.Safe -> readCard(fileName, zip, checked)
    }
  }

  private fun readCard(fileName: String, zip: ZipArchive, entries: ZipCheck.Safe): CardFileRead {
    val cardEntry = entries.byPath[CARD_ENTRY] ?: return CardFileRead.Failed(missingCard(fileName))
    val json = zip.declaredContent(cardEntry).use { it.readBytes() }
    return when (val card = CardJson.read(json)) {
      is CardJsonRead.Card -> CardFileRead.Card(imported(card.card, zip, entries))
      CardJsonRead.Damaged -> CardFileRead.Failed(ImportFailure.Damaged(DamagedAs.Zip))
      CardJsonRead.NotACard -> CardFileRead.Failed(ImportFailure.NotACharacterCard)
    }
  }

  private fun missingCard(fileName: String) = when {
    fileName.endsWith(CHARX_EXTENSION, ignoreCase = true) -> ImportFailure.Damaged(DamagedAs.CharxWithoutCard)
    else -> ImportFailure.NotACharacterCard
  }

  private fun imported(card: ParsedCard, zip: ZipArchive, entries: ZipCheck.Safe): ImportedCard {
    val staged = mutableMapOf<String, StagedAsset>()
    val resolved = card.assets.map { asset ->
      val file = asset.embeddedPath()?.let { path ->
        entries.byPath[path]?.takeUnless(ZipEntryInfo::isDirectory)?.let { entry ->
          staged.getOrPut(path) { staging.file { out -> zip.declaredContent(entry).use { it.copyTo(out) } } }
        }
      }
      ResolvedAsset(asset.toAsset(file), file)
    }
    val avatarIndex = avatarIndex(card.assets, resolved)
    val avatar = avatarIndex?.let { resolved[it].file }
    val others = resolved.filterIndexed { index, _ -> index != avatarIndex }
    return ImportedCard.WithFiles(
      parsed = card,
      avatar = avatar?.hash,
      assets = others.map { it.asset },
      staged = staging.keep(listOfNotNull(avatar) + others.mapNotNull { it.file }),
    )
  }

  private fun avatarIndex(entries: List<CardAssetEntry>, resolved: List<ResolvedAsset>): Int? {
    val storedIcons = entries.indices.filter { entries[it].type == ICON_ASSET_TYPE && resolved[it].file != null }
    return storedIcons.firstOrNull { entries[it].name == MAIN_ICON_NAME } ?: storedIcons.firstOrNull()
  }

  private fun CardAssetEntry.embeddedPath(): String? =
    uri?.takeIf { it.startsWith(EMBEDDED_URI_PREFIX) }?.removePrefix(EMBEDDED_URI_PREFIX)?.let(ZipPath::of)
}

internal object ZipCheck {
  sealed interface Result

  class Refused(val reason: ImportFailure) : Result

  class Safe(val byPath: Map<String, ZipEntryInfo>) : Result

  fun check(all: List<ZipEntryInfo>): Result {
    val paths = all.map { it to ZipPath.of(it.name) }
    val cardEntries = paths.filter { (_, path) -> path == CARD_ENTRY }.map { it.first }
    val tooLarge = listOfNotNull(
      SizeLimit.CardJson.takeIf { cardEntries.any { it.size > JSON_FILE_LIMIT_BYTES } },
      SizeLimit.ZipEntryCount.takeIf { all.size > CardLimits.ZIP_ENTRIES },
      SizeLimit.ZipEntrySize.takeIf { all.any { it.size > CardLimits.ZIP_ENTRY_BYTES } },
    )
    return when {
      paths.any { (entry, path) -> path == null || expandsTooMuch(entry.size, entry.compressedSize) } ->
        Refused(ImportFailure.Unsafe)
      tooLarge.isNotEmpty() -> Refused(ImportFailure.TooLarge(tooLarge.first()))
      else -> Safe(paths.mapNotNull { (entry, path) -> path?.let { it to entry } }.toMap())
    }
  }
}
