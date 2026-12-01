package dev.marzahn.gloriana.logic.connection

import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

private suspend fun ConnectionTokenFactors.calibrated(
  id: Uuid,
  reported: Long,
  estimated: Int,
  used: TokenFactor = TokenFactor.Neutral,
): TokenFactorUpdate = calibrate(id, used, TokenCount(estimated, CountKind.Estimate), reported)

class TokenFactorStorageTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aNewConnectionStartsAtANeutralFactor() = runTest {
    ConnectionLibrary(directory).use { library ->
      val made = library.created(draft())

      assertEquals(TokenFactor.Neutral, library.tokenFactors.factor(made.id))
    }
  }

  @Test
  fun theCalibratedFactorSurvivesARestart() = runTest {
    val id = ConnectionLibrary(directory).use { library ->
      val made = library.created(draft())

      assertEquals(
        TokenFactorUpdate.Calibrated(TokenFactor.of(1.2)),
        library.tokenFactors.calibrated(made.id, reported = 200, estimated = 100),
      )
      made.id
    }

    ConnectionLibrary(directory).use { library ->
      assertEquals(TokenFactor.of(1.2), library.tokenFactors.factor(id))
    }
  }

  @Test
  fun calibrationStartsFromTheFactorTheEstimateUsed() = runTest {
    ConnectionLibrary(directory).use { library ->
      val made = library.created(draft())
      library.tokenFactors.calibrated(made.id, reported = 200, estimated = 100)

      library.tokenFactors.calibrated(made.id, reported = 200, estimated = 100, used = TokenFactor.of(1.2))

      assertEquals(1.44, checkNotNull(library.tokenFactors.factor(made.id)).value, 1e-9)
    }
  }

  @Test
  fun aReplyEstimatedWithAnOlderFactorLeavesTheNewerOne() = runTest {
    ConnectionLibrary(directory).use { library ->
      val made = library.created(draft())
      library.tokenFactors.calibrated(made.id, reported = 200, estimated = 100)

      val late = library.tokenFactors.calibrated(made.id, reported = 50, estimated = 100)

      assertEquals(TokenFactorUpdate.Calibrated(TokenFactor.of(1.2)), late)
      assertEquals(TokenFactor.of(1.2), library.tokenFactors.factor(made.id))
    }
  }

  @Test
  fun aCalibrationArrivingAfterAModelChangeLeavesTheNewModelNeutral() = runTest {
    ConnectionLibrary(directory).use { library ->
      val made = library.created(draft())
      library.tokenFactors.calibrated(made.id, reported = 200, estimated = 100)
      library.repository.update(made.id, draft(model = "model-2"))

      library.tokenFactors.calibrated(made.id, reported = 200, estimated = 100, used = TokenFactor.of(1.2))

      assertEquals(TokenFactor.Neutral, library.tokenFactors.factor(made.id))
    }
  }

  @Test
  fun anExactCountLeavesTheStoredFactor() = runTest {
    ConnectionLibrary(directory).use { library ->
      val made = library.created(draft())
      library.tokenFactors.calibrated(made.id, reported = 200, estimated = 100)

      library.tokenFactors.calibrate(made.id, TokenFactor.Neutral, TokenCount(100, CountKind.Exact), reported = 200)

      assertEquals(TokenFactor.of(1.2), library.tokenFactors.factor(made.id))
    }
  }

  @Test
  fun anEditThatKeepsTheModelKeepsTheFactor() = runTest {
    ConnectionLibrary(directory).use { library ->
      val made = library.created(draft())
      library.tokenFactors.calibrated(made.id, reported = 200, estimated = 100)

      library.repository.update(made.id, draft(name = "Renamed"))
      library.repository.updateSamplers(made.id) { it.samplers.copy(temperature = 0.5) }

      assertEquals(TokenFactor.of(1.2), library.tokenFactors.factor(made.id))
    }
  }

  @Test
  fun aNewModelStartsAgainAtANeutralFactor() = runTest {
    ConnectionLibrary(directory).use { library ->
      val made = library.created(draft())
      library.tokenFactors.calibrated(made.id, reported = 200, estimated = 100)

      library.repository.update(made.id, draft(model = "model-2"))

      assertEquals(TokenFactor.Neutral, library.tokenFactors.factor(made.id))
    }
  }

  @Test
  fun aCalibrationThatChangesTheFactorWritesTheRowAndOneThatDoesNotLeavesIt() = runTest {
    ConnectionLibrary(directory).use { library ->
      val made = library.created(draft())
      val before = library.database.connectionDao().find(made.id)

      library.tokenFactors.calibrated(made.id, reported = 0, estimated = 100)
      assertEquals(before, library.database.connectionDao().find(made.id))

      library.tokenFactors.calibrated(made.id, reported = 120, estimated = 100)
      val after = checkNotNull(library.database.connectionDao().find(made.id))
      assertEquals(1.04, after.tokenFactor, 1e-9)
      assertEquals(true, after.updatedAt > checkNotNull(before).updatedAt)
      assertEquals(before.copy(tokenFactor = after.tokenFactor, updatedAt = after.updatedAt), after)
    }
  }

  @Test
  fun aConnectionThatIsGoneHasNoFactor() = runTest {
    ConnectionLibrary(directory).use { library ->
      val gone = Uuid.random()

      assertNull(library.tokenFactors.factor(gone))
      assertEquals(TokenFactorUpdate.Gone, library.tokenFactors.calibrated(gone, reported = 1, estimated = 1))
    }
  }
}
