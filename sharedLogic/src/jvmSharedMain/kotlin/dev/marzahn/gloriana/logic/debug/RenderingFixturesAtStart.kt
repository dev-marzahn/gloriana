package dev.marzahn.gloriana.logic.debug

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CardJsonWithAvatar
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.storage.DatabaseOpenedAtStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

enum class RenderingFixtureSwitch(override val key: String) : DebugSwitch {
  Load("rendering.fixtures"),
}

class RenderingFixturesAtStart internal constructor(
  private val characters: CharacterRepository,
  private val switches: DebugSwitches,
  private val log: ProblemLog,
  private val database: DatabaseOpenedAtStart,
  scope: ApplicationScope,
) {
  val loaded: Deferred<List<FileImportResult>> = scope.async {
    failingAs({
      log.record("The rendering fixtures could not be loaded", it)
      emptyList()
    }) {
      if (!switches.isOn(RenderingFixtureSwitch.Load)) return@failingAs emptyList()
      database.opened.await()
      loadAll()
    }
  }

  private suspend fun loadAll(): List<FileImportResult> = characters.importCards(
    cards = RenderingFixtures.all().map { fixture ->
      CardJsonWithAvatar(
        name = "${fixture.name}.json",
        cardJson = fixture.cardBytes(),
        avatarFile = null,
      )
    },
    alreadyInLibrary = AlreadyInLibraryQuestion { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel) },
  )
}
