package dev.marzahn.gloriana.logic.di

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.problemLogModule
import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.assets.AssetPurge
import dev.marzahn.gloriana.logic.assets.AssetReferences
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.assets.PurgeOutcome
import dev.marzahn.gloriana.logic.assets.PurgeRule
import dev.marzahn.gloriana.logic.assets.assetsModule
import dev.marzahn.gloriana.logic.characters.CardFixtures
import dev.marzahn.gloriana.logic.characters.CharacterLibrary
import dev.marzahn.gloriana.logic.characters.ImporterCorpus
import dev.marzahn.gloriana.logic.characters.charactersModule
import dev.marzahn.gloriana.logic.chat.chatsTestModule
import dev.marzahn.gloriana.logic.debug.DebugSignal
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.files.CorpusFile
import dev.marzahn.gloriana.logic.lorebook.lorebookModule
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.PersonaLibrary
import dev.marzahn.gloriana.logic.personas.personasModule
import dev.marzahn.gloriana.logic.settings.settingsModule
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.LogsOfChats
import dev.marzahn.gloriana.logic.storage.storageModule
import dev.marzahn.gloriana.logic.summary.summaryModule
import dev.marzahn.gloriana.logic.variables.variablesModule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import org.koin.dsl.bind
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AssetPurgeGraphTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun assembledGraphPurgeKeepsAssetsFromCharactersPersonasAndExtraBindings() = runTest {
    CharacterLibrary(directory).use { characters ->
      val character = characters.importedCharacter(ImporterCorpus.ccv3PngFile)
      val personas = PersonaLibrary(directory, characters.database)
      val personaAvatar = assertIs<AvatarPick.Picked>(
        personas.repository.pickAvatar(CorpusFile("persona.png", CardFixtures.image(55))),
      ).avatar
      personas.created(PersonaFields(name = "Wren", avatar = personaAvatar))
      val extraAsset = assertIs<AvatarPick.Picked>(
        characters.saves.pickAvatar(CorpusFile("extra.png", CardFixtures.image(77))),
      ).avatar
      class ExtraAssetReferences(private val hash: AssetHash) : AssetReferences {
        override suspend fun referencedHashes(): Set<AssetHash> = setOf(hash)
      }
      Files.writeString(directory.resolve("last-purge"), System.currentTimeMillis().toString())
      val app = koinApplication {
        modules(
          problemLogModule,
          storageModule,
          assetsModule,
          settingsModule,
          charactersModule,
          personasModule,
          chatsTestModule,
          lorebookModule,
          variablesModule,
          summaryModule,
          module {
            single<GlorianaDatabase> { characters.database }
            single { LibraryDirectory { directory } }
            single { ApplicationScope(UnconfinedTestDispatcher(testScheduler)) { failure -> throw failure } }
            single<DebugSwitches> { noDebugSwitches }
            single<Faults> { Faults.None }
            single<LogsOfChats> { LogsOfChats { } }
            single { ExtraAssetReferences(extraAsset) } bind AssetReferences::class
          },
        )
      }
      try {
        val purge = app.koin.get<AssetPurge>()
        assertEquals(PurgeOutcome.Completed(0), purge.run(PurgeRule.Now))
        val stored = characters.storedFiles()
        assertTrue(checkNotNull(character.avatar).hex in stored)
        assertTrue(personaAvatar.hex in stored)
        assertTrue(extraAsset.hex in stored)
      } finally {
        app.close()
      }
    }
  }

  private val noDebugSwitches = object : DebugSwitches {
    override fun isOn(switch: DebugSwitch) = false

    override fun take(signal: DebugSignal) = false
  }
}
