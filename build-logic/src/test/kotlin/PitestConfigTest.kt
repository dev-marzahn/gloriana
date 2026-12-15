import kotlin.test.Test
import kotlin.test.assertEquals

class PitestConfigTest {
  @Test
  fun unsetOrBlankTargetsParseToEmptySet() {
    assertEquals(emptySet(), PitestConfig.parseTargets(null))
    assertEquals(emptySet(), PitestConfig.parseTargets(""))
    assertEquals(emptySet(), PitestConfig.parseTargets(" , , "))
  }

  @Test
  fun commaSeparatedGlobsAreTrimmedAndDeduplicated() {
    assertEquals(
      setOf("dev.marzahn.gloriana.a.Foo*", "dev.marzahn.gloriana.b.Bar*"),
      PitestConfig.parseTargets(" dev.marzahn.gloriana.a.Foo* , dev.marzahn.gloriana.b.Bar*, dev.marzahn.gloriana.a.Foo* "),
    )
  }
}
