import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PitestPluginTest {
  private lateinit var projectDir: File
  private val baseEnv: Map<String, String> =
    System.getenv().filterKeys {
      it != "MUTATION_TARGETS" &&
        it != "MUTATION_TESTS" &&
        it != "MUTATION_MODULES" &&
        it != "MUTATION_MATRIX"
    }

  @BeforeAll
  fun setUpFixture(@TempDir tempDir: File) {
    projectDir = createFixtureProject(tempDir)
  }

  @BeforeEach
  fun clearPreviousReports() {
    File(projectDir, "kmpAlpha/build/reports/pitest").deleteRecursively()
    File(projectDir, "jvmBeta/build/reports/pitest").deleteRecursively()
  }

  @Test
  fun unsetTargetsSkipsAllPitestTasksAndWritesNoReports() {
    val result = runMutation(targets = null)

    assertEquals(TaskOutcome.SKIPPED, result.task(":kmpAlpha:pitest")?.outcome)
    assertEquals(TaskOutcome.SKIPPED, result.task(":jvmBeta:pitest")?.outcome)
    assertFalse(reportFile("kmpAlpha").exists())
    assertFalse(reportFile("jvmBeta").exists())
  }

  @Test
  fun d1ScopesMutationsToTargetClassInKmpModuleAndPassesOtherModules() {
    val result = runMutation(targets = "dev.marzahn.gloriana.fixture.Target*")

    assertEquals(TaskOutcome.SUCCESS, result.task(":kmpAlpha:pitest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, result.task(":jvmBeta:pitest")?.outcome)
    assertFalse(reportFile("jvmBeta").exists())

    val report = reportFile("kmpAlpha")
    assertTrue(report.isFile, "Expected mutations.xml at $report")
    val mutations = parseMutations(report)
    assertTrue(mutations.isNotEmpty(), "Expected mutations in targeted KMP classes")

    val mutatedClasses = mutations.map { it.mutatedClass }.toSet()
    assertTrue(mutatedClasses.all { it.startsWith("dev.marzahn.gloriana.fixture.Target") })
    assertTrue(mutatedClasses.contains("dev.marzahn.gloriana.fixture.TargetService"))
    assertTrue(mutatedClasses.contains("dev.marzahn.gloriana.fixture.TargetData"))
    assertFalse(mutatedClasses.any { it.contains("OtherService") })
    assertFalse(mutatedClasses.any { it.contains("BetaService") })
  }

  @Test
  fun d1ScopesMutationsToTargetClassInJvmModuleAndPassesOtherModules() {
    val result = runMutation(targets = "dev.marzahn.gloriana.other.BetaService*")

    assertEquals(TaskOutcome.SUCCESS, result.task(":kmpAlpha:pitest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, result.task(":jvmBeta:pitest")?.outcome)
    assertFalse(reportFile("kmpAlpha").exists())

    val report = reportFile("jvmBeta")
    assertTrue(report.isFile, "Expected mutations.xml at $report")
    val mutations = parseMutations(report)
    assertTrue(mutations.isNotEmpty(), "Expected mutations in BetaService")
    assertTrue(mutations.all { it.mutatedClass == "dev.marzahn.gloriana.other.BetaService" })
    assertTrue(mutations.any { it.status == "KILLED" }, "Expected at least one KILLED mutation")
  }

  @Test
  fun d2FiltersDataClassAndCoroutineGeneratedCodeOnKmpModule() {
    val result = runMutation(targets = "dev.marzahn.gloriana.fixture.Target*")
    assertEquals(TaskOutcome.SUCCESS, result.task(":kmpAlpha:pitest")?.outcome)

    val mutations = parseMutations(reportFile("kmpAlpha"))
    assertTrue(
      mutations.any {
        it.mutatedClass == "dev.marzahn.gloriana.fixture.TargetData" &&
          it.mutatedMethod == "isPositive" &&
          it.status == "KILLED"
      },
      "Expected TargetData.isPositive to be mutated and killed so data-class filtering is non-vacuous",
    )
    assertTrue(
      mutations.any {
        it.mutatedClass == "dev.marzahn.gloriana.fixture.TargetService" &&
          it.status == "KILLED"
      },
      "Expected at least one KILLED mutation in TargetService",
    )

    val mutatedClasses = mutations.map { it.mutatedClass }.toSet()
    assertFalse(mutatedClasses.any { it.endsWith("\$WhenMappings") })
    assertFalse(
      mutatedClasses.any { it.endsWith("\$\$serializer") },
      "Expected no mutations in generated \$\$serializer classes, found: ${mutations.filter { it.mutatedClass.endsWith("\$\$serializer") }}",
    )

    val forbiddenMethods = setOf("copy", "copy\$default", "equals", "hashCode", "toString")
    assertFalse(mutations.any { it.mutatedMethod in forbiddenMethods || it.mutatedMethod.startsWith("component") })
    assertFalse(mutations.any { it.description.contains("closeFinally") })
    assertFalse(mutations.any { it.description.contains("ResultKt::throwOnFailure") })
  }

  @Test
  fun d4ScopesExecutedTestsWhenMutationTestsIsSetAndUsesDefaultWhenUnset() {
    val narrowed = runMutation(
      targets = "dev.marzahn.gloriana.fixture.Target*",
      tests = "dev.marzahn.gloriana.otherfixture.*",
    )
    assertEquals(TaskOutcome.SUCCESS, narrowed.task(":kmpAlpha:pitest")?.outcome)
    val narrowedMutations = parseMutations(reportFile("kmpAlpha"))
    assertTrue(narrowedMutations.isNotEmpty(), "Expected mutations in targeted classes")
    assertTrue(
      narrowedMutations.all { it.status == "NO_COVERAGE" },
      "Expected TargetServiceTest to be excluded when MUTATION_TESTS names another package, got: $narrowedMutations",
    )

    clearPreviousReports()
    val matching = runMutation(
      targets = "dev.marzahn.gloriana.fixture.Target*",
      tests = "dev.marzahn.gloriana.fixture.*",
    )
    assertEquals(TaskOutcome.SUCCESS, matching.task(":kmpAlpha:pitest")?.outcome)
    val matchingMutations = parseMutations(reportFile("kmpAlpha"))
    assertTrue(matchingMutations.any { it.status == "KILLED" }, "Expected matching test package to kill mutations")

    clearPreviousReports()
    val unset = runMutation(targets = "dev.marzahn.gloriana.fixture.Target*", tests = null)
    assertEquals(TaskOutcome.SUCCESS, unset.task(":kmpAlpha:pitest")?.outcome)
    val unsetMutations = parseMutations(reportFile("kmpAlpha"))
    assertTrue(
      unsetMutations.any { it.status == "KILLED" },
      "Expected unset MUTATION_TESTS to run every test (PitestConfig.testsToRun)",
    )
  }

  @Test
  fun d4FullMutationMatrixListsEveryKillingTestWhenMutationMatrixIsSet() {
    val result = runMutation(
      targets = "dev.marzahn.gloriana.fixture.TargetData",
      tests = "dev.marzahn.gloriana.fixture.*",
      modules = ":kmpAlpha",
      matrix = "true",
    )
    assertEquals(TaskOutcome.SUCCESS, result.task(":kmpAlpha:pitest")?.outcome)
    assertEquals(null, result.task(":jvmBeta:pitest"))
    val mutations = parseMutations(reportFile("kmpAlpha"))
    val positiveKills = mutations
      .filter { it.mutatedMethod == "isPositive" && it.status == "KILLED" }
      .flatMap { it.killingTests }
      .toSet()
    assertTrue(
      positiveKills.any { it.contains("TargetServiceTest") } &&
        positiveKills.any { it.contains("TargetDataDuplicateTest") },
      "Expected killingTests to list both tests that kill TargetData.isPositive, got: $positiveKills",
    )
  }

  private fun runMutation(
    targets: String?,
    tests: String? = null,
    modules: String? = null,
    matrix: String? = null,
  ) =
    GradleRunner.create()
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withEnvironment(
        buildMap {
          putAll(baseEnv)
          if (targets != null) put("MUTATION_TARGETS", targets)
          if (tests != null) put("MUTATION_TESTS", tests)
          if (modules != null) put("MUTATION_MODULES", modules)
          if (matrix != null) put("MUTATION_MATRIX", matrix)
        },
      )
      .withArguments("mutation")
      .build()

  private fun reportFile(moduleName: String): File =
    File(projectDir, "$moduleName/build/reports/pitest/mutations.xml")

  private data class MutationEntry(
    val status: String,
    val mutatedClass: String,
    val mutatedMethod: String,
    val description: String,
    val killingTests: List<String>,
  )

  private fun parseMutations(reportFile: File): List<MutationEntry> {
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(reportFile)
    val nodes = doc.getElementsByTagName("mutation")
    return (0 until nodes.length).map { index ->
      val element = nodes.item(index) as Element
      MutationEntry(
        status = element.getAttribute("status"),
        mutatedClass = element.textOf("mutatedClass"),
        mutatedMethod = element.textOf("mutatedMethod"),
        description = element.textOf("description"),
        killingTests = element.textOf("killingTests").split('|').map { it.trim() }.filter { it.isNotEmpty() },
      )
    }
  }

  private fun Element.textOf(tagName: String): String =
    getElementsByTagName(tagName).item(0)?.textContent.orEmpty()

  private fun createFixtureProject(tempDir: File): File {
    val kotlinVersion = requireNotNull(System.getProperty("test.kotlin.version"))
    val kotlinxSerializationVersion = requireNotNull(System.getProperty("test.kotlinx.serialization.version"))
    val junitVersion = requireNotNull(System.getProperty("test.junit.version"))
    val pitestVersion = requireNotNull(System.getProperty("test.pitest.version"))
    val pitestJunit5Version = requireNotNull(System.getProperty("test.pitest.junit5.version"))
    val testMaxHeap = requireNotNull(System.getProperty("test.max.heap"))

    val projectDir = File(tempDir, "project").apply { mkdirs() }
    File(projectDir, "gradle").mkdirs()
    File(projectDir, "gradle/libs.versions.toml").writeText(
      """
      [versions]
      kotlin = "$kotlinVersion"
      kotlinx-serialization = "$kotlinxSerializationVersion"
      junit = "$junitVersion"
      pitest = "$pitestVersion"
      pitest-junit5 = "$pitestJunit5Version"
      test-max-heap = "$testMaxHeap"

      [libraries]
      kotlin-stdlib = { module = "org.jetbrains.kotlin:kotlin-stdlib", version.ref = "kotlin" }
      kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "kotlinx-serialization" }
      kotlin-test = { module = "org.jetbrains.kotlin:kotlin-test", version.ref = "kotlin" }
      kotlin-test-junit5 = { module = "org.jetbrains.kotlin:kotlin-test-junit5", version.ref = "kotlin" }
      junit-bom = { module = "org.junit:junit-bom", version.ref = "junit" }
      junit-platform-launcher = { module = "org.junit.platform:junit-platform-launcher" }
      pitest-command-line = { module = "org.pitest:pitest-command-line", version.ref = "pitest" }
      pitest-junit5-plugin = { module = "org.pitest:pitest-junit5-plugin", version.ref = "pitest-junit5" }
      """.trimIndent(),
    )

    File(projectDir, "settings.gradle.kts").writeText(
      """
      rootProject.name = "pitest-fixture"

      dependencyResolutionManagement {
        repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
        repositories {
          mavenCentral()
        }
      }

      include(":kmpAlpha")
      include(":jvmBeta")
      """.trimIndent(),
    )

    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("gloriana.pitest-root")
      }
      """.trimIndent(),
    )

    writeKmpAlphaModule(projectDir)
    writeJvmBetaModule(projectDir)
    return projectDir
  }

  private fun writeKmpAlphaModule(projectDir: File) {
    val moduleDir = File(projectDir, "kmpAlpha").apply { mkdirs() }
    File(moduleDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("org.jetbrains.kotlin.multiplatform")
        id("gloriana.serialization")
        id("gloriana.pitest")
      }

      kotlin {
        jvm()
        sourceSets {
          jvmMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
          }
          jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlin.test.junit5)
            implementation(project.dependencies.platform(libs.junit.bom))
            runtimeOnly(libs.junit.platform.launcher)
          }
        }
      }

      tasks.named<Test>("jvmTest") {
        useJUnitPlatform()
        systemProperty("gloriana.fixture.prefix", "ok")
      }
      """.trimIndent(),
    )

    val mainDir = File(moduleDir, "src/jvmMain/kotlin/dev/marzahn/gloriana/fixture").apply { mkdirs() }
    File(mainDir, "TargetService.kt").writeText(
      """
      package dev.marzahn.gloriana.fixture

      import kotlin.coroutines.Continuation
      import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
      import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
      import kotlinx.serialization.Serializable

      @Serializable
      enum class TargetKind {
        ALPHA,
        BETA,
      }

      @Serializable
      sealed interface TargetResult {
        @Serializable
        data class Ok(val value: Int) : TargetResult
      }

      @Serializable
      data class TargetData(val label: String, val count: Int) {
        fun isPositive(): Boolean = count > 0
      }

      class TargetService {
        suspend fun format(data: TargetData, kind: TargetKind): String {
          val adjusted = suspendIncrement(data.count)
          val tag = when (kind) {
            TargetKind.ALPHA -> "A"
            TargetKind.BETA -> "B"
          }
          val prefix = System.getProperty("gloriana.fixture.prefix", "")
          return AutoCloseable {}.use {
            if (data.isPositive() && adjusted > 1) "${'$'}prefix:${'$'}tag:${'$'}{data.label}:${'$'}adjusted" else "small"
          }
        }

        private suspend fun suspendIncrement(value: Int): Int =
          suspendCoroutineUninterceptedOrReturn { cont: Continuation<Int> ->
            cont.resumeWith(Result.success(value + 1))
            COROUTINE_SUSPENDED
          }
      }
      """.trimIndent(),
    )

    File(mainDir, "OtherService.kt").writeText(
      """
      package dev.marzahn.gloriana.fixture

      class OtherService {
        fun compute(x: Int): Int = if (x > 0) x + 1 else x - 1
      }
      """.trimIndent(),
    )

    val testDir = File(moduleDir, "src/jvmTest/kotlin/dev/marzahn/gloriana/fixture").apply { mkdirs() }
    File(testDir, "TargetServiceTest.kt").writeText(
      """
      package dev.marzahn.gloriana.fixture

      import kotlin.coroutines.Continuation
      import kotlin.coroutines.EmptyCoroutineContext
      import kotlin.coroutines.startCoroutine
      import kotlinx.serialization.json.Json
      import kotlin.test.Test
      import kotlin.test.assertEquals
      import kotlin.test.assertFalse
      import kotlin.test.assertTrue

      class TargetServiceTest {
        @Test
        fun formatsAlphaAndBetaValues() {
          val service = TargetService()
          assertTrue(TargetData("hi", 2).isPositive())
          assertFalse(TargetData("hi", 0).isPositive())
          assertEquals("ok:A:hi:3", runSuspend { service.format(TargetData("hi", 2), TargetKind.ALPHA) })
          assertEquals("ok:B:hi:2", runSuspend { service.format(TargetData("hi", 1), TargetKind.BETA) })
          assertEquals("small", runSuspend { service.format(TargetData("hi", 0), TargetKind.ALPHA) })
          val encoded = Json.encodeToString(TargetData.serializer(), TargetData("hi", 2))
          assertEquals(TargetData("hi", 2), Json.decodeFromString(TargetData.serializer(), encoded))
          val encodedKind = Json.encodeToString(TargetKind.serializer(), TargetKind.ALPHA)
          assertEquals(TargetKind.ALPHA, Json.decodeFromString(TargetKind.serializer(), encodedKind))
          val encodedResult = Json.encodeToString(TargetResult.serializer(), TargetResult.Ok(1))
          assertEquals(TargetResult.Ok(1), Json.decodeFromString(TargetResult.serializer(), encodedResult))
        }

        private fun <T> runSuspend(block: suspend () -> T): T {
          var outcome: Result<T>? = null
          block.startCoroutine(
            Continuation(EmptyCoroutineContext) { result ->
              outcome = result
            },
          )
          return requireNotNull(outcome).getOrThrow()
        }
      }
      """.trimIndent(),
    )

    File(testDir, "TargetDataDuplicateTest.kt").writeText(
      """
      package dev.marzahn.gloriana.fixture

      import kotlin.test.Test
      import kotlin.test.assertFalse
      import kotlin.test.assertTrue

      class TargetDataDuplicateTest {
        @Test
        fun checksPositive() {
          assertTrue(TargetData("a", 1).isPositive())
          assertFalse(TargetData("a", 0).isPositive())
        }
      }
      """.trimIndent(),
    )

    val otherTestDir = File(moduleDir, "src/jvmTest/kotlin/dev/marzahn/gloriana/otherfixture").apply { mkdirs() }
    File(otherTestDir, "OtherFixtureTest.kt").writeText(
      """
      package dev.marzahn.gloriana.otherfixture

      import dev.marzahn.gloriana.fixture.OtherService
      import kotlin.test.Test
      import kotlin.test.assertEquals

      class OtherFixtureTest {
        @Test
        fun computesPositive() {
          assertEquals(2, OtherService().compute(1))
        }
      }
      """.trimIndent(),
    )
  }

  private fun writeJvmBetaModule(projectDir: File) {
    val moduleDir = File(projectDir, "jvmBeta").apply { mkdirs() }
    File(moduleDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("gloriana.kotlin-jvm")
        id("gloriana.pitest")
      }
      """.trimIndent(),
    )

    val mainDir = File(moduleDir, "src/main/kotlin/dev/marzahn/gloriana/other").apply { mkdirs() }
    File(mainDir, "BetaService.kt").writeText(
      """
      package dev.marzahn.gloriana.other

      class BetaService {
        fun doubleValue(n: Int): Int = n * 2
      }
      """.trimIndent(),
    )

    val testDir = File(moduleDir, "src/test/kotlin/dev/marzahn/gloriana/other").apply { mkdirs() }
    File(testDir, "BetaServiceTest.kt").writeText(
      """
      package dev.marzahn.gloriana.other

      import kotlin.test.Test
      import kotlin.test.assertEquals

      class BetaServiceTest {
        @Test
        fun doublesInput() {
          assertEquals(4, BetaService().doubleValue(2))
        }
      }
      """.trimIndent(),
    )
  }
}
