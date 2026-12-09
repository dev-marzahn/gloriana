package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.card.ParsedCard
import dev.marzahn.gloriana.logic.characters.storage.CharacterContent
import dev.marzahn.gloriana.logic.characters.storage.CharacterRowContent
import dev.marzahn.gloriana.logic.files.ExportDestination
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.storage.StoredJson
import kotlinx.serialization.json.JsonObject

internal interface CardReader {
  fun read(file: PickedFile): CardFileRead

  fun readWithCardJson(cardJson: ByteArray, avatarFile: PickedFile?): CardFileRead
}

internal class CardJsonWithAvatar(
  val name: String,
  val cardJson: ByteArray,
  val avatarFile: PickedFile?,
)

internal interface CardWriter {
  fun write(
    card: StoredCard,
    lorebook: JsonObject?,
    regexScripts: List<JsonObject>,
    format: CardFormat,
    destination: ExportDestination,
  ): ExportResult
}

internal sealed interface CardFileRead {
  class Card(val card: ImportedCard) : CardFileRead

  data class Failed(val reason: ImportFailure) : CardFileRead
}

internal data class StoredCard(val character: Character, val verbatim: JsonObject)

internal interface StagedFiles {
  fun commit()

  fun discard()
}

internal sealed class ImportedCard : AutoCloseable {
  abstract val parsed: ParsedCard

  abstract fun commit()

  abstract fun newCharacter(): CharacterContent

  abstract fun replacing(previous: Character): CharacterContent

  protected fun content(avatar: AssetHash?, assets: List<CharacterAsset>, pronouns: Pronouns) = CharacterContent(
    CharacterRowContent(
      fields = parsed.fields,
      avatar = avatar,
      pronouns = pronouns,
      kept = parsed.kept,
      cardJson = StoredJson.encodeToString(parsed.verbatim),
    ),
    assets,
    lorebook,
    parsed.embeddedRegexScripts,
  )

  val lorebook: FileLorebook?
    get() = parsed.embeddedLorebook?.let { FileLorebook(it, parsed.fields.name) }

  class WithFiles(
    override val parsed: ParsedCard,
    private val avatar: AssetHash?,
    private val assets: List<CharacterAsset>,
    private val staged: StagedFiles,
  ) : ImportedCard() {
    private var committed = false

    override fun commit() {
      staged.commit()
      committed = true
    }

    override fun newCharacter() = content(avatar, assets, parsed.pronouns)

    override fun replacing(previous: Character) = content(avatar, assets, previous.pronouns)

    fun withOverlay(override: ParsedCard): WithFiles = WithFiles(
      parsed = parsed.copy(
        fields = override.fields,
        kept = override.kept.copy(hasEmbeddedLorebook = parsed.embeddedLorebook != null),
        verbatim = override.verbatim,
      ),
      avatar = avatar,
      assets = assets,
      staged = staged,
    )

    override fun close() {
      if (!committed) staged.discard()
    }
  }

  class JsonOnly(override val parsed: ParsedCard, private val assets: List<CharacterAsset>) : ImportedCard() {
    override fun commit() = Unit

    override fun newCharacter() = content(avatar = null, assets, parsed.pronouns)

    override fun replacing(previous: Character): CharacterContent {
      val storedFiles = previous.assets.filter { it.source is AssetSource.Stored }
      val storedNames = storedFiles.map { it.name to it.extension }.toSet()
      val fromJson = assets.filterNot { it.name to it.extension in storedNames }
      return content(previous.avatar, fromJson + storedFiles, previous.pronouns)
    }

    override fun close() = Unit
  }
}
