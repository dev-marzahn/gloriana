import org.gradle.api.tasks.testing.Test as GradleTest
import org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions
import org.gradle.testfixtures.ProjectBuilder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestTierTagsTest {
  @Test
  fun heavyTagMatchesEffectiveTestTierFilters() {
    val heavyTag = readTagConstant("HEAVY_TAG")
    val project = ProjectBuilder.builder().build()
    project.pluginManager.apply("org.jetbrains.kotlin.jvm")
    project.pluginManager.apply("conventions.test-tiers")

    val fastTestOptions = project.tasks.named("fastTest", GradleTest::class.java).get().options as JUnitPlatformOptions
    val heavyTestOptions = project.tasks.named("heavyTest", GradleTest::class.java).get().options as JUnitPlatformOptions

    assertTrue(
      heavyTag in fastTestOptions.excludeTags,
      "Expected fastTest effective excludeTags (${fastTestOptions.excludeTags}) to contain HEAVY_TAG ($heavyTag)",
    )
    assertTrue(
      heavyTag in heavyTestOptions.includeTags,
      "Expected heavyTest effective includeTags (${heavyTestOptions.includeTags}) to contain HEAVY_TAG ($heavyTag)",
    )
  }

  @Test
  fun isolatedTestsCarryTheTagsTheBuildRunsApart() {
    assertEquals(
      IsolatedTests.entries.associateWith { it.tag },
      mapOf(
        IsolatedTests.JcefLive to readTagConstant("JCEF_LIVE_TAG"),
        IsolatedTests.DesktopWindow to readTagConstant("DESKTOP_WINDOW_TAG"),
      ),
    )
  }

  private fun readTagConstant(name: String): String {
    val source = File(requireNotNull(System.getProperty("test.heavy.tests.source"))).readText()
    val match = Regex("""const val $name = "([^"]+)"""").find(source)
    return requireNotNull(match) { "Could not find const val $name in HeavyTests.kt" }.groupValues[1]
  }
}
