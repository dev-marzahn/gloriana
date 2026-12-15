package dev.marzahn.gloriana.logic.personas

import dev.marzahn.gloriana.logic.assets.AssetPurge
import dev.marzahn.gloriana.logic.assets.AssetStore
import dev.marzahn.gloriana.logic.assets.AssetWriteLock
import dev.marzahn.gloriana.logic.assets.AvatarFiles
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.assets.AvatarPicker
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.assets.PurgeOutcome
import dev.marzahn.gloriana.logic.assets.PurgeRule
import dev.marzahn.gloriana.logic.assets.StorageFullException
import dev.marzahn.gloriana.logic.characters.CardFixtures
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.ImporterCorpus
import dev.marzahn.gloriana.logic.characters.storage.CharacterAssetReferences
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.files.GoneFile
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.personas.storage.PersonaAssetReferences
import dev.marzahn.gloriana.logic.settings.DefaultedDeleteResult
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.attachmentRows
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PersonaAvatarStorageTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun pickingAnAvatarMatchesCharacterRulesAndReportsStorageFull() = runTest {
    PersonaLibrary(directory).use { library ->
      val stripped = library.repository.pickAvatar(ImporterCorpus.ccv3PngFile)
      assertEquals(AvatarPick.Picked(CardFixtures.sha256(CardFixtures.image(30))), stripped)
      assertEquals(AvatarPick.NotAnImage, library.repository.pickAvatar(CorpusFile("notes.txt", "text".toByteArray())))
      assertEquals(AvatarPick.CantBeOpened, library.repository.pickAvatar(GoneFile("missing.png")))

      val fullRepo = PersonaRepository(
        library.database.personaDao(),
        library.writes,
        library.default,
        LorebookLinkSaves(library.database.attachmentRows(library.updatedAt)),
        AvatarPicker(AvatarFiles { throw StorageFullException(RuntimeException("full")) }, library.lock),
      )
      assertEquals(AvatarPick.StorageFull, fullRepo.pickAvatar(CorpusFile("a.png", CardFixtures.image(10))))
    }
  }

  @Test
  fun settingReplacingClearingAndDeletingReleasesUnusedAvatarAssets() = runTest {
    PersonaLibrary(directory).use { library ->
      val purge = assetPurge(library.assets, library.database, library.lock, library.updatedAt)
      val first = assertIs<AvatarPick.Picked>(
        library.repository.pickAvatar(CorpusFile("first.png", CardFixtures.image(20))),
      ).avatar

      val persona = library.created(wren().copy(avatar = first))
      assertEquals(first, library.stored(persona.id).fields.avatar)
      assertEquals(PurgeOutcome.Completed(0), purge.run(PurgeRule.Now))
      assertTrue(first in storedHashes(library))

      val second = assertIs<AvatarPick.Picked>(
        library.repository.pickAvatar(CorpusFile("second.png", CardFixtures.image(60))),
      ).avatar
      assertEquals(
        PersonaSaveResult.Saved(persona.id),
        library.repository.update(persona.id, persona.fields.copy(avatar = second)),
      )
      assertEquals(second, library.stored(persona.id).fields.avatar)
      assertEquals(PurgeOutcome.Completed(1), purge.run(PurgeRule.Now))
      assertFalse(first in storedHashes(library))
      assertTrue(second in storedHashes(library))

      assertEquals(
        PersonaSaveResult.Saved(persona.id),
        library.repository.update(persona.id, persona.fields.copy(avatar = null)),
      )
      assertNull(library.stored(persona.id).fields.avatar)
      assertEquals(PurgeOutcome.Completed(1), purge.run(PurgeRule.Now))
      assertFalse(second in storedHashes(library))

      val third = assertIs<AvatarPick.Picked>(
        library.repository.pickAvatar(CorpusFile("third.png", CardFixtures.image(100))),
      ).avatar
      assertEquals(
        PersonaSaveResult.Saved(persona.id),
        library.repository.update(persona.id, persona.fields.copy(avatar = third)),
      )
      assertEquals(DefaultedDeleteResult.Deleted, library.repository.delete(persona.id))
      assertEquals(PurgeOutcome.Completed(1), purge.run(PurgeRule.Now))
      assertFalse(third in storedHashes(library))
    }
  }

  @Test
  fun clearingAPersonaAvatarKeepsAnAssetStillUsedByACharacter() = runTest {
    CharacterLibrary(directory).use { characters ->
      val personas = PersonaLibrary(directory, characters.database)
      val purge = assetPurge(characters.assets, characters.database, characters.lock, characters.updatedAt)
      val character = characters.importedCharacter(ImporterCorpus.ccv3PngFile)
      val shared = checkNotNull(character.avatar)
      val persona = personas.created(wren().copy(avatar = shared))

      assertEquals(DefaultedDeleteResult.Deleted, personas.repository.delete(persona.id))
      assertEquals(PurgeOutcome.Completed(0), purge.run(PurgeRule.Now))
      assertTrue(shared.hex in characters.storedFiles())
    }
  }

  private fun assetPurge(
    store: AssetStore,
    database: GlorianaDatabase,
    lock: AssetWriteLock,
    clock: UpdatedAtClock,
  ): AssetPurge = AssetPurge(
    store = store,
    library = LibraryDirectory { directory },
    references = listOf(
      CharacterAssetReferences(database.characterDao()),
      PersonaAssetReferences(database.personaDao()),
    ),
    lock = lock,
    clock = clock,
  )

  private fun storedHashes(library: PersonaLibrary) = library.assets.storedFiles().map { it.hash }.toSet()
}
