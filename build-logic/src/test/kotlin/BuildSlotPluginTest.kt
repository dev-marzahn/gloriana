import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BuildSlotPluginTest {
  private lateinit var projectDir: File
  private val baseEnv: Map<String, String> = System.getenv().filterKeys { it != BuildSlot.CPUS_ENV }

  @BeforeAll
  fun setUpFixture(@TempDir tempDir: File) {
    val kotlinVersion = requireNotNull(System.getProperty("test.kotlin.version"))
    val junitVersion = requireNotNull(System.getProperty("test.junit.version"))
    val pitestVersion = requireNotNull(System.getProperty("test.pitest.version"))
    val pitestJunit5Version = requireNotNull(System.getProperty("test.pitest.junit5.version"))
    val testMaxHeap = requireNotNull(System.getProperty("test.max.heap"))

    projectDir = File(tempDir, "slot-fixture").apply { mkdirs() }
    File(projectDir, "gradle").mkdirs()
    File(projectDir, "gradle/libs.versions.toml").writeText(
      """
      [versions]
      kotlin = "$kotlinVersion"
      junit = "$junitVersion"
      pitest = "$pitestVersion"
      pitest-junit5 = "$pitestJunit5Version"
      test-max-heap = "$testMaxHeap"

      [libraries]
      kotlin-stdlib = { module = "org.jetbrains.kotlin:kotlin-stdlib", version.ref = "kotlin" }
      kotlin-test-junit5 = { module = "org.jetbrains.kotlin:kotlin-test-junit5", version.ref = "kotlin" }
      junit-bom = { module = "org.junit:junit-bom", version.ref = "junit" }
      junit-platform-launcher = { module = "org.junit.platform:junit-platform-launcher" }
      pitest-command-line = { module = "org.pitest:pitest-command-line", version.ref = "pitest" }
      pitest-junit5-plugin = { module = "org.pitest:pitest-junit5-plugin", version.ref = "pitest-junit5" }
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
      import info.solidsoft.gradle.pitest.PitestTask
      import org.gradle.api.tasks.testing.Test

      plugins {
        id("gloriana.kotlin-jvm")
        id("gloriana.pitest")
      }

      tasks.register("printSlotConfig") {
        val testHeap = tasks.named<Test>("test").map { it.maxHeapSize.orEmpty() }
        val testForks = tasks.named<Test>("test").map { it.maxParallelForks }
        val pitThreads = tasks.named<PitestTask>("pitest").flatMap { it.threads }
        val pitMainArgs = tasks.named<PitestTask>("pitest").flatMap { it.mainProcessJvmArgs }
        val pitChildArgs = tasks.named<PitestTask>("pitest").flatMap { it.childProcessJvmArgs }
        doLast {
          println("TEST_HEAP=${'$'}{testHeap.get()}")
          println("TEST_FORKS=${'$'}{testForks.get()}")
          println("PIT_THREADS=${'$'}{pitThreads.get()}")
          println("PIT_MAIN_ARGS=${'$'}{pitMainArgs.get().joinToString(",")}")
          println("PIT_CHILD_ARGS=${'$'}{pitChildArgs.get().joinToString(",")}")
        }
      }
      """.trimIndent(),
    )
  }

  @Test
  fun unsetBuildSlotCpusDefaultsToTwoAndAppliesHeapCaps() {
    val config = runPrintConfig(cpus = null)

    assertEquals("768m", config["TEST_HEAP"])
    assertEquals("1", config["TEST_FORKS"])
    assertEquals("1", config["PIT_THREADS"])
    assertTrue(config["PIT_MAIN_ARGS"].orEmpty().contains("-Xmx1g"))
    assertTrue(config["PIT_CHILD_ARGS"].orEmpty().contains("-Xmx1g"))
  }

  @Test
  fun twoCpusRunsOneForkAndOnePitThread() {
    val config = runPrintConfig(cpus = "2")

    assertEquals("1", config["TEST_FORKS"])
    assertEquals("1", config["PIT_THREADS"])
  }

  @Test
  fun fiveCpusRunsThreeForksAndThreePitThreads() {
    val config = runPrintConfig(cpus = " 5 ")

    assertEquals("3", config["TEST_FORKS"])
    assertEquals("3", config["PIT_THREADS"])
  }

  @Test
  fun eightCpusRunsFourForksAndFourPitThreads() {
    val config = runPrintConfig(cpus = "8")

    assertEquals("4", config["TEST_FORKS"])
    assertEquals("4", config["PIT_THREADS"])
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

  private fun runPrintConfig(cpus: String?): Map<String, String> {
    val output = gradleRunner(cpus).build().output

    return output.lineSequence()
      .filter { it.contains("=") && (it.startsWith("TEST_") || it.startsWith("PIT_")) }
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
