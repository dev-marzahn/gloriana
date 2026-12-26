package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.brand.avatarGradientColors
import dev.marzahn.gloriana.logic.characters.CardFixtures.sha256
import dev.marzahn.gloriana.logic.characters.files.PlaceholderAvatar
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.files.FailingToReadFile
import dev.marzahn.gloriana.logic.files.GoneFile
import dev.marzahn.gloriana.logic.roles.PromptRole
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val SAVED_AT_MILLIS = 1_800_000_000_500
private const val SAVED_AT_SECONDS = 1_800_000_000L

class CharacterSavesTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var library: CharacterLibrary

  @BeforeEach
  fun open() {
    library = CharacterLibrary(directory)
  }

  @AfterEach
  fun close() = library.close()

  @Test
  fun anEditChangesOnlyTheEditedFieldsAndSetsTheModificationDate() = runTest {
    val isolde = library.importedCharacter(ImporterCorpus.ccv3Json)
    library.clock.epochMillis = SAVED_AT_MILLIS

    val saved = edit(isolde) { it.copy(fields = it.fields.copy(description = "A retired cartographer.")) }

    assertEquals(CharacterSaveResult.Saved(isolde.id), saved)
    val after = library.character(isolde.id)
    assertEquals(isolde.fields.copy(description = "A retired cartographer."), after.fields)
    assertEquals(isolde.kept.copy(modificationDate = SAVED_AT_SECONDS), after.kept)
    assertEquals(isolde.assets, after.assets)
    assertEquals(isolde.importedAt, after.importedAt)
  }

  @Test
  fun anEditOfACardWithoutDatesSetsOnlyTheModificationDate() = runTest {
    val brannoc = library.importedCharacter(ImporterCorpus.ccv2Json)
    library.clock.epochMillis = SAVED_AT_MILLIS

    edit(brannoc) { it.copy(fields = it.fields.copy(personality = "Gentle")) }

    val kept = library.character(brannoc.id).kept
    assertEquals(null, kept.creationDate)
    assertEquals(SAVED_AT_SECONDS, kept.modificationDate)
  }

  @Test
  fun anUpdateWhileEditingKeepsWhatTheUserChangedAndTakesTheRest() = runTest {
    val tamsin = library.importedCharacter(ImporterCorpus.charx)
    val loaded = CharacterDraft.of(tamsin)
    val edited = loaded.copy(fields = loaded.fields.copy(personality = "Warm"))
    library.importOne(ImporterCorpus.charxUpdated, AlreadyInLibraryChoice.Update)

    library.saves.save(tamsin.id, loaded, edited)

    val after = library.character(tamsin.id)
    assertEquals("Warm", after.fields.personality)
    assertEquals("Retired.", after.fields.description)
    assertEquals("1.1", after.fields.characterVersion)
    assertEquals(listOf("Evening."), after.fields.alternateGreetings)
    assertEquals(listOf("river"), after.kept.tags)
  }

  @Test
  fun anEditSavesThePronounsTheUserChangedTrimmedAndKeepsTheOthers() = runTest {
    val ash = library.importedCharacter(ImporterCorpus.withPronouns)
    val brannoc = library.importedCharacter(ImporterCorpus.ccv2Json)

    edit(ash) { it.copy(pronouns = it.pronouns.copy(subject = " she ", objective = "")) }
    edit(brannoc) { it.copy(fields = it.fields.copy(description = "Changed.")) }

    assertEquals(ash.pronouns.copy(subject = "she", objective = null), library.character(ash.id).pronouns)
    assertEquals(brannoc.pronouns, library.character(brannoc.id).pronouns)
  }

  @Test
  fun tagsTheUserDidNotEditStayExactly() = runTest {
    val card = """{"spec": "chara_card_v3", "data": {"name": "Ren", "tags": ["a, b", " spaced "]}}"""
    val ren = library.importedCharacter(CorpusFile("ren.json", card.toByteArray()))

    edit(ren) { it.copy(fields = it.fields.copy(description = "Changed.")) }

    assertEquals(listOf("a, b", " spaced "), library.character(ren.id).kept.tags)
  }

  @Test
  fun editedTagsAreSplitOnCommasTrimmedAndEmptyOnesDropped() = runTest {
    val ren = library.importedCharacter(ImporterCorpus.ccv3Json)

    edit(ren) { it.copy(tagsText = " maps ,, sea  ,") }

    assertEquals(listOf("maps", "sea"), library.character(ren.id).tags)
  }

  @Test
  fun anEditThatKeepsTheGreetingsLeavesTheirRowsAlone() = runTest {
    val brannoc = library.importedCharacter(ImporterCorpus.ccv2Json)

    edit(brannoc) { it.copy(fields = it.fields.copy(description = "Changed.")) }

    assertEquals(emptyList(), library.database.tombstoneDao().all())
  }

  @Test
  fun anEditThatChangesTheGreetingsReplacesTheirRows() = runTest {
    val brannoc = library.importedCharacter(ImporterCorpus.ccv2Json)

    edit(brannoc) { it.copy(fields = it.fields.copy(alternateGreetings = listOf("Back again?"))) }

    assertEquals(listOf("Back again?"), library.character(brannoc.id).fields.alternateGreetings)
    assertEquals(2, library.database.tombstoneDao().all().size)
  }

  @Test
  fun aNewCharacterKeepsItsOpeningIdGetsBothDatesItsNoteDefaultsAndComesFirst() = runTest {
    library.importedCharacter(ImporterCorpus.ccv2Json)
    library.clock.epochMillis = SAVED_AT_MILLIS
    val opening = Uuid.random()
    val draft = CharacterDraft.New.let {
      it.copy(fields = it.fields.copy(name = "Nell", description = "A baker."), tagsText = "bread, town")
    }

    val saved = assertIs<CharacterSaveResult.Saved>(library.saves.create(opening, draft))

    assertEquals(opening, saved.id)
    val nell = library.character(saved.id)
    assertEquals(saved.id, library.list().first().id)
    assertEquals(CharacterNote("", depth = 4, role = PromptRole.System), nell.fields.characterNote)
    assertEquals("A baker.", nell.fields.description)
    assertEquals(
      KeptCardFields(creationDate = SAVED_AT_SECONDS, modificationDate = SAVED_AT_SECONDS),
      nell.kept,
    )
    assertEquals(listOf("bread", "town"), nell.tags)
  }

  @Test
  fun aBlankNameIsRefusedAndNothingIsWritten() = runTest {
    val wren = library.importedCharacter(ImporterCorpus.ccv1Json)
    val blank = CharacterDraft.New.let { it.copy(fields = it.fields.copy(name = " \t")) }

    val created = library.saves.create(Uuid.random(), blank)
    val edited = edit(wren) { it.copy(fields = it.fields.copy(name = "")) }

    assertEquals(CharacterSaveResult.NameMissing, created)
    assertEquals(CharacterSaveResult.NameMissing, edited)
    assertEquals(listOf(wren.id), library.list().map { it.id })
    assertEquals(wren, library.character(wren.id))
  }

  @Test
  fun savingADeletedCharacterSaysItIsGone() = runTest {
    val wren = library.importedCharacter(ImporterCorpus.ccv1Json)
    library.deletes.delete(wren.id, ChatsOfDeletedCharacter.Keep)

    val saved = edit(wren) { it.copy(fields = it.fields.copy(description = "Changed.")) }

    assertEquals(CharacterSaveResult.Gone, saved)
    assertEquals(emptyList(), library.list())
  }

  @Test
  fun anEditedCcv1CardIsWrittenAsCcv3WithItsFields() = runTest {
    val wren = library.importedCharacter(ImporterCorpus.ccv1Json)

    edit(wren) { it.copy(fields = it.fields.copy(creator = "harbour")) }

    val card = exportedJson(wren.id)
    assertEquals("chara_card_v3", card.getValue("spec").jsonPrimitive.content)
    assertEquals("harbour", card.data.getValue("creator").jsonPrimitive.content)
    assertEquals("A lighthouse keeper.", card.data.getValue("description").jsonPrimitive.content)
  }

  @Test
  fun anEditedCcv1CardMovesItsKeptKeysIntoDataAndLeavesNoStaleCopyAtTheRoot() = runTest {
    val card = """{"name": "Ren", "description": "d", "tags": ["old"], "source": ["https://example.com/ren"]}"""
    val ren = library.importedCharacter(CorpusFile("ren.json", card.toByteArray()))

    edit(ren) { it.copy(tagsText = "new") }

    val exported = exportedJson(ren.id)
    assertEquals(listOf("new"), library.character(ren.id).tags)
    assertEquals("new", exported.data.getValue("tags").jsonArray.single().jsonPrimitive.content)
    assertEquals("https://example.com/ren", exported.data.getValue("source").jsonArray.single().jsonPrimitive.content)
    assertTrue("tags" !in exported && "source" !in exported)
  }

  @Test
  fun anEditedCardKeepsKeysOutsideTheSpecAndItsLorebook() = runTest {
    val brannoc = library.importedCharacter(ImporterCorpus.ccv2Json)
    val tamsin = library.importedCharacter(ImporterCorpus.charx)

    edit(brannoc) { it.copy(fields = it.fields.copy(description = "Changed.")) }
    edit(tamsin) { it.copy(fields = it.fields.copy(description = "Changed.")) }

    val brannocCard = exportedJson(brannoc.id)
    assertEquals("kept", brannocCard.getValue("MARKER-OUTSIDE").jsonPrimitive.content)
    assertEquals("3", brannocCard.data.extension("other_app").getValue("mood").jsonPrimitive.content)
    val lorebook = exportedJson(tamsin.id).data.getValue("character_book").jsonObject
    assertEquals("River lore", lorebook.getValue("name").jsonPrimitive.content)
  }

  @Test
  fun anEditedAndANewCharacterExportAndImportAgainWithTheSameFieldsAndKeptKeys() = runTest {
    val tamsin = library.importedCharacter(ImporterCorpus.charx)
    val brannoc = library.importedCharacter(ImporterCorpus.ccv2Json)
    library.clock.epochMillis = SAVED_AT_MILLIS
    edit(tamsin) {
      it.copy(
        fields = it.fields.copy(description = "Changed.", groupOnlyGreetings = listOf("All aboard.")),
        pronouns = Pronouns(subject = "she", objective = "her"),
        tagsText = "river, ferry",
      )
    }
    edit(brannoc) { it.copy(fields = it.fields.copy(personality = "Gentle")) }
    val nell = CharacterDraft.New.let { it.copy(fields = it.fields.copy(name = "Nell", firstMessage = "Fresh bread?")) }
    val created = library.saves.create(Uuid.random(), nell.copy(pronouns = Pronouns(subject = "she")))
    val ids = listOf(tamsin.id, brannoc.id, assertIs<CharacterSaveResult.Saved>(created).id)

    val reimported = ids.map { library.character(it) }.associate { saved ->
      val (_, png) = library.export(saved.id, CardFormat.Png)
      val (_, json) = library.export(saved.id, CardFormat.Json)
      val fromPng = library.importedCharacter(CorpusFile("again.png", png))
      val fromJson = library.importedCharacter(CorpusFile("again.json", json))

      val pngAvatar = saved.avatar ?: sha256(PlaceholderAvatar.png(avatarGradientColors(saved.id)))
      val withoutFiles = saved.assets.filterNot { it.source is AssetSource.Stored }
      assertEquals(saved.comparable().copy(avatar = pngAvatar), fromPng.comparable())
      assertEquals(saved.comparable().copy(avatar = null, assets = withoutFiles), fromJson.comparable())
      saved.id to listOf(fromPng.id, fromJson.id)
    }

    reimported.getValue(brannoc.id).map { exportedJson(it) }.forEach { card ->
      assertEquals("kept", card.getValue("MARKER-OUTSIDE").jsonPrimitive.content)
      assertEquals("3", card.data.extension("other_app").getValue("mood").jsonPrimitive.content)
    }
    reimported.getValue(tamsin.id).map { library.character(it) }.forEach { again ->
      assertEquals(listOf("River lore"), library.attachedLorebooks(again.id).map { it.name })
    }
  }

  @Test
  fun aPickedPngIsStoredWithoutItsCardChunks() = runTest {
    val picked = library.saves.pickAvatar(ImporterCorpus.ccv3PngFile)

    assertEquals(AvatarPick.Picked(sha256(CardFixtures.image(30))), picked)
    assertTrue(sha256(CardFixtures.image(30)).hex in library.storedFiles())
  }

  @Test
  fun aPickedJpegGifOrWebpIsStoredAsTheFileIs() = runTest {
    val images = listOf(
      byteArrayOf(-1, -40, -1, -32) + ByteArray(20),
      "GIF89a".toByteArray() + ByteArray(20),
      "RIFF".toByteArray() + ByteArray(4) + "WEBPVP8 ".toByteArray() + ByteArray(20),
      byteArrayOf(-1, -40, -1, -39),
    )

    images.forEach { bytes ->
      assertEquals(AvatarPick.Picked(sha256(bytes)), library.saves.pickAvatar(CorpusFile("avatar", bytes)))
    }
  }

  @Test
  fun aFileThatIsNotAnImageOrCannotBeReadSaysSoAndLeavesNothingBehind() = runTest {
    val text = CorpusFile("notes.txt", "just some words".toByteArray())
    val broken = CorpusFile("broken.png", CardFixtures.image(30).copyOf(20))

    assertEquals(AvatarPick.NotAnImage, library.saves.pickAvatar(text))
    assertEquals(AvatarPick.NotAnImage, library.saves.pickAvatar(broken))
    assertEquals(AvatarPick.CantBeOpened, library.saves.pickAvatar(GoneFile("gone.png")))
    assertEquals(AvatarPick.CantBeOpened, library.saves.pickAvatar(FailingToReadFile("unplugged.png")))
    assertEquals(emptySet(), library.storedFiles())
    assertEquals(emptyList(), library.stagingFiles())
  }

  @Test
  fun aPickedAvatarIsSavedWithTheCharacter() = runTest {
    val wren = library.importedCharacter(ImporterCorpus.ccv1Json)
    val picked = assertIs<AvatarPick.Picked>(library.saves.pickAvatar(CorpusFile("a.png", CardFixtures.image(90))))

    edit(wren) { it.copy(avatar = picked.avatar) }

    assertEquals(picked.avatar, library.character(wren.id).avatar)
  }

  private suspend fun edit(character: Character, change: (CharacterDraft) -> CharacterDraft): CharacterSaveResult {
    val loaded = CharacterDraft.of(character)
    return library.saves.save(character.id, loaded, change(loaded))
  }

  private suspend fun exportedJson(id: Uuid): JsonObject =
    CardSources.cardJson(CorpusFile("card.json", library.export(id, CardFormat.Json).second))

  private val JsonObject.data get() = getValue("data").jsonObject

  private fun JsonObject.extension(key: String) = getValue("extensions").jsonObject.getValue(key).jsonObject

  private fun Character.comparable() = copy(
    id = Uuid.NIL,
    importedAt = 0,
    keptFields = when (val kept = keptFields) {
      is StoredKeptFields.Readable -> StoredKeptFields.Readable(kept.fields.copy(tags = emptyList()))
      StoredKeptFields.Unreadable -> kept
    },
  )
}
