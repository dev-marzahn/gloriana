import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BuildSlotPluginTest {
  private lateinit var projectDir: File
  private val baseEnv: Map<String, String> = System.getenv().filterKeys { it != BuildSlot.CPUS_ENV }

  @BeforeAll
  fun setUpFixture(@TempDir tempDir: File) {
    val kotlinVersion = requireNotNull(System.getProperty("test.kotlin.version"))
    val junitVersion = requireNotNull(System.getProperty("test.junit.version"))
    val testMaxHeap = requireNotNull(System.getProperty("test.max.heap"))

    projectDir = File(tempDir, "slot-fixture").apply { mkdirs() }
    File(projectDir, "gradle").mkdirs()
    File(projectDir, "gradle/libs.versions.toml").writeText(
      """
      [versions]
      kotlin = "$kotlinVersion"
      junit = "$junitVersion"
      test-max-heap = "$testMaxHeap"

      [libraries]
      kotlin-test-junit5 = { module = "org.jetbrains.kotlin:kotlin-test-junit5", version.ref = "kotlin" }
      junit-bom = { module = "org.junit:junit-bom", version.ref = "junit" }
      junit-platform-launcher = { module = "org.junit.platform:junit-platform-launcher" }
      """.trimIndent(),
    )

    File(projectDir, "settings.gradle.kts").writeText(
      """
      rootProject.name = "slot-fixture"

      dependencyResolutionManagement {
        repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
        repositories {
          mavenCentral()
        }
      }
      """.trimIndent(),
    )

    File(projectDir, "build.gradle.kts").writeText(
      """
      import org.gradle.api.tasks.testing.Test

      plugins {
        id("gloriana.kotlin-jvm")
      }

      tasks.register("printSlotConfig") {
        val testHeap = tasks.named<Test>("test").map { it.maxHeapSize.orEmpty() }
        val testForks = tasks.named<Test>("test").map { it.maxParallelForks }
        doLast {
          println("TEST_HEAP=${'$'}{testHeap.get()}")
          println("TEST_FORKS=${'$'}{testForks.get()}")
        }
      }
      """.trimIndent(),
    )
  }

  @Test
  fun unsetBuildSlotCpusDefaultsToTwoAndAppliesHeapCap() {
    val config = runPrintConfig(cpus = null)

    assertEquals("768m", config["TEST_HEAP"])
    assertEquals("1", config["TEST_FORKS"])
  }

  @Test
  fun twoCpusRunsOneFork() {
    val config = runPrintConfig(cpus = "2")

    assertEquals("1", config["TEST_FORKS"])
  }

  @Test
  fun fiveCpusRunsThreeForks() {
    val config = runPrintConfig(cpus = " 5 ")

    assertEquals("3", config["TEST_FORKS"])
  }

  @Test
  fun eightCpusRunsFourForks() {
    val config = runPrintConfig(cpus = "8")

    assertEquals("4", config["TEST_FORKS"])
  }

  @Test
  fun nonNumericBuildSlotCpusFailsTheBuild() {
    val output = runPrintConfigFailure(cpus = "abc")

    assertTrue(output.contains("${BuildSlot.CPUS_ENV} must be a positive integer, got 'abc'"))
  }

  @Test
  fun zeroBuildSlotCpusFailsTheBuild() {
    val output = runPrintConfigFailure(cpus = "0")

    assertTrue(output.contains("${BuildSlot.CPUS_ENV} must be a positive integer, got '0'"))
  }

  @Test
  fun negativeBuildSlotCpusFailsTheBuild() {
    val output = runPrintConfigFailure(cpus = "-3")

    assertTrue(output.contains("${BuildSlot.CPUS_ENV} must be a positive integer, got '-3'"))
  }

  @Test
  fun blankBuildSlotCpusFailsTheBuild() {
    val output = runPrintConfigFailure(cpus = "  ")

    assertTrue(output.contains("${BuildSlot.CPUS_ENV} must be a positive integer, got '  '"))
  }

  @Test
  fun buildLogicBuildScriptMatchesBuildSlotRules() {
    val script = File(requireNotNull(System.getProperty("test.build.logic.script"))).readText()

    assertTrue(
      script.contains("""providers.environmentVariable("${BuildSlot.CPUS_ENV}")"""),
      "Expected build-logic/build.gradle.kts to read ${BuildSlot.CPUS_ENV}",
    )
    assertTrue(
      script.contains("val buildSlotDefaultCpus = ${BuildSlot.DEFAULT_CPUS}"),
      "Expected build-logic/build.gradle.kts default CPUs to match BuildSlot.DEFAULT_CPUS (${BuildSlot.DEFAULT_CPUS})",
    )
    val expectedError = assertFailsWith<IllegalArgumentException> { BuildSlot.parseCpus("abc") }.message
    assertEquals("${BuildSlot.CPUS_ENV} must be a positive integer, got 'abc'", expectedError)
    assertTrue(
      script.contains("""${BuildSlot.CPUS_ENV} must be a positive integer, got '${'$'}raw'"""),
      "Expected build-logic/build.gradle.kts validation message to match BuildSlot.parseCpus",
    )
    assertTrue(
      script.contains(".map { cpus -> (cpus + 1) / 2 }"),
      "Expected build-logic/build.gradle.kts fork formula to match BuildSlot.halfTheSlot",
    )
    for (cpus in 1..16) {
      assertEquals((cpus + 1) / 2, BuildSlot.halfTheSlot(cpus))
    }
  }

  private fun runPrintConfig(cpus: String?): Map<String, String> {
    val output = gradleRunner(cpus).build().output

    return output.lineSequence()
      .filter { it.contains("=") && it.startsWith("TEST_") }
      .associate { line ->
        val idx = line.indexOf('=')
        line.substring(0, idx) to line.substring(idx + 1)
      }
  }

  private fun runPrintConfigFailure(cpus: String): String =
    gradleRunner(cpus).buildAndFail().output

  private fun gradleRunner(cpus: String?): GradleRunner {
    val env = if (cpus == null) baseEnv else baseEnv + (BuildSlot.CPUS_ENV to cpus)
    return GradleRunner.create()
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withEnvironment(env)
      .withArguments("printSlotConfig", "--configuration-cache")
  }
}
