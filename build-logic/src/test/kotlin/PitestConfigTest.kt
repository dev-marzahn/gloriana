import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PitestConfigTest {
  @Test
  fun unsetOrBlankListsParseToEmptySet() {
    assertEquals(emptySet(), PitestConfig.parseList(null))
    assertEquals(emptySet(), PitestConfig.parseList(""))
    assertEquals(emptySet(), PitestConfig.parseList(" , , "))
  }

  @Test
  fun commaSeparatedGlobsAreTrimmedAndDeduplicated() {
    assertEquals(
      setOf("dev.marzahn.gloriana.a.Foo*", "dev.marzahn.gloriana.b.Bar*"),
      PitestConfig.parseList(" dev.marzahn.gloriana.a.Foo* , dev.marzahn.gloriana.b.Bar*, dev.marzahn.gloriana.a.Foo* "),
    )
  }

  @Test
  fun chosenTestsReplaceEveryTestAndNoneChosenRunsThemAll() {
    assertEquals(setOf("dev.marzahn.gloriana.logic.chat.*"), PitestConfig.testsToRun(setOf("dev.marzahn.gloriana.logic.chat.*")))
    assertEquals(setOf("dev.marzahn.gloriana.*Test", "dev.marzahn.gloriana.*Test\$*"), PitestConfig.testsToRun(emptySet()))
  }

  @Test
  fun pitRunsOnlyInChosenModulesAndEverywhereWhenNoneAreChosen() {
    assertTrue(PitestConfig.runsIn(setOf(":sharedLogic"), ":sharedLogic"))
    assertFalse(PitestConfig.runsIn(setOf(":sharedLogic"), ":sharedUI"))
    assertTrue(PitestConfig.runsIn(emptySet(), ":sharedUI"))
  }

  @Test
  fun truthyFlagAcceptsTrueAndOneOnly() {
    assertTrue(PitestConfig.isTruthy("true"))
    assertTrue(PitestConfig.isTruthy(" TRUE "))
    assertTrue(PitestConfig.isTruthy("1"))
    assertFalse(PitestConfig.isTruthy(null))
    assertFalse(PitestConfig.isTruthy(""))
    assertFalse(PitestConfig.isTruthy("false"))
    assertFalse(PitestConfig.isTruthy("0"))
  }
}
