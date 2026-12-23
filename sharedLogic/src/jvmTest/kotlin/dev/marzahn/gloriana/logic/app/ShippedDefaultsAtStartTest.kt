package dev.marzahn.gloriana.logic.app

import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.assets.assetsModule
import dev.marzahn.gloriana.logic.chat.chatsTestModule
import dev.marzahn.gloriana.logic.debug.FaultInjected
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.lorebook.lorebookModule
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.logic.personas.PersonaWritePoint
import dev.marzahn.gloriana.logic.personas.personasModule
import dev.marzahn.gloriana.logic.presets.PresetLookup
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.presetsModule
import dev.marzahn.gloriana.logic.settings.settingsModule
import dev.marzahn.gloriana.logic.storage.DatabaseOpenedAtStart
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.storageModule
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import dev.marzahn.gloriana.logic.variables.variablesModule
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import org.koin.core.KoinApplication
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private val nothingLogged = ProblemLog { message, cause -> throw AssertionError("Logged: $message", cause) }

class ShippedDefaultsAtStartTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aFreshInstallHasTheDefaultPersonaAndTheDefaultPresetOnceStarted() = runTest {
    repeat(2) {
      started(Faults.None).use { app ->
        app.written()

        val personas = app.koin.get<PersonaRepository>()
        val presets = app.koin.get<PresetRepository>()
        assertEquals(listOf("User"), personas.personas().first().map { it.fields.name })
        assertEquals(personas.personas().first().single().id, app.koin.get<PersonaLookup>().default().first())
        assertEquals(listOf("Default"), presets.presets().first().map { it.name })
        assertEquals(presets.presets().first().single().id, app.koin.get<PresetLookup>().default().first())
      }
    }
  }

  @Test
  fun aShippedWriteThatFailsIsLoggedKeepsTheAppRunningAndIsTriedAgainAtTheNextStart() = runTest {
    val personaWriteFails = Faults { point ->
      if (point == PersonaWritePoint.InsertRowWritten) throw FaultInjected(point)
    }
    val logged = mutableListOf<Pair<String, Throwable>>()
    started(personaWriteFails, ProblemLog { message, cause -> logged += message to cause }).use { app ->
      app.written()
      assertEquals(
        listOf("The shipped default Persona could not be written; the next start tries again"),
        logged.map { it.first },
      )
      assertEquals(FaultInjected::class.java.name, logged.single().second.toString())

      assertNull(app.koin.get<PersonaLookup>().default().first())
      assertEquals(listOf("Default"), app.koin.get<PresetRepository>().presets().first().map { it.name })
    }

    started(Faults.None).use { app ->
      app.written()
      assertEquals(listOf("User"), app.koin.get<PersonaRepository>().personas().first().map { it.fields.name })
    }
  }

  @Test
  fun theShippedWriteWaitsUntilTheDatabaseIsOpened() = runBlocking {
    val openerBlocked = CountDownLatch(1)
    val openHeld = CountDownLatch(1)
    Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { opener ->
      opener.executor.execute {
        openerBlocked.countDown()
        openHeld.await()
      }
      openerBlocked.await()
      val heldOpen = module {
        single(createdAtStart = true) {
          DatabaseOpenedAtStart(get(), ApplicationScope(opener) { failure -> throw failure })
        }
      }
      started(Faults.None, extra = heldOpen).use { app ->
        val shipped = app.koin.get<ShippedDefaultsAtStart>().written

        assertFalse(shipped.isCompleted)
        assertNull(app.koin.get<PersonaLookup>().default().first())
        assertFalse(shipped.isCompleted)

        openHeld.countDown()
        shipped.await()
        assertNotNull(app.koin.get<PersonaLookup>().default().first())
        assertNotNull(app.koin.get<PresetLookup>().default().first())
      }
    }
  }

  private suspend fun KoinApplication.written() = koin.get<ShippedDefaultsAtStart>().written.await()

  private fun started(faults: Faults, log: ProblemLog = nothingLogged, extra: Module = module { }) =
    koinApplication {
      modules(
        storageModule,
        assetsModule,
        settingsModule,
        presetsModule,
        personasModule,
        shippedDefaultsModule,
        chatsTestModule,
        lorebookModule,
        variablesModule,
        module {
          single { guardedGlorianaDatabase(directory) }
          single { LibraryDirectory { directory } }
          single { faults }
          single { log }
        },
        extra,
      )
    }

  private inline fun KoinApplication.use(block: (KoinApplication) -> Unit) = try {
    AutoCloseable { stopWorkThenCloseDatabase() }.use { block(this) }
  } finally {
    close()
  }

  private fun KoinApplication.stopWorkThenCloseDatabase() {
    koin.get<ApplicationScope>().stopBeforeItsDatabaseCloses()
    koin.get<GlorianaDatabase>().close()
  }
}
