import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TestTiersPluginTest {
  private lateinit var projectDir: File

  @BeforeAll
  fun setUpFixture(@TempDir tempDir: File) {
    val kotlinVersion = requireNotNull(System.getProperty("test.kotlin.version"))
    val junitVersion = requireNotNull(System.getProperty("test.junit.version"))
    val testMaxHeap = requireNotNull(System.getProperty("test.max.heap"))
    val androidCompileSdk = requireNotNull(System.getProperty("test.android.compile.sdk"))
    val androidMinSdk = requireNotNull(System.getProperty("test.android.min.sdk"))
    val androidTargetSdk = requireNotNull(System.getProperty("test.android.target.sdk"))

    projectDir = File(tempDir, "tiers-fixture").apply { mkdirs() }
    System.getProperty("test.local.properties")?.let(::File)?.takeIf { it.isFile }?.let {
      it.copyTo(File(projectDir, "local.properties"), overwrite = true)
    }
    File(projectDir, "gradle").mkdirs()
    File(projectDir, "gradle/libs.versions.toml").writeText(
      """
      [versions]
      android-compileSdk = "$androidCompileSdk"
      android-minSdk = "$androidMinSdk"
      android-targetSdk = "$androidTargetSdk"
      kotlin = "$kotlinVersion"
      junit = "$junitVersion"
      test-max-heap = "$testMaxHeap"

      [libraries]
      kotlin-stdlib = { module = "org.jetbrains.kotlin:kotlin-stdlib", version.ref = "kotlin" }
      kotlin-test-junit5 = { module = "org.jetbrains.kotlin:kotlin-test-junit5", version.ref = "kotlin" }
      junit-bom = { module = "org.junit:junit-bom", version.ref = "junit" }
      junit-platform-launcher = { module = "org.junit.platform:junit-platform-launcher" }
      """.trimIndent(),
    )

    File(projectDir, "settings.gradle.kts").writeText(
      """
      rootProject.name = "tiers-fixture"

      dependencyResolutionManagement {
        repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
        repositories {
          google()
          mavenCentral()
        }
      }
      include(":mixed")
      include(":fastOnly")
      include(":kmpMixed")
      """.trimIndent(),
    )

    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        base
      }
      """.trimIndent(),
    )

    val mixedDir = File(projectDir, "mixed").apply { mkdirs() }
    File(mixedDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("gloriana.kotlin-jvm")
      }
      """.trimIndent(),
    )
    File(mixedDir, "src/test/kotlin/TierSampleTest.kt").apply {
      parentFile.mkdirs()
      writeText(
        """
        import org.junit.jupiter.api.Tag
        import kotlin.test.Test
        import kotlin.test.assertTrue

        @Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
        @Retention(AnnotationRetention.RUNTIME)
        @Tag("heavy")
        @Tag("ui")
        annotation class SampleHeavyUi

        class FastSampleTest {
          @Test
          fun fastCase() {
            assertTrue(true)
          }
        }

        @SampleHeavyUi
        class HeavySampleTest {
          @Test
          fun heavyCase() {
            assertTrue(true)
          }
        }
        """.trimIndent(),
      )
    }

    val fastOnlyDir = File(projectDir, "fastOnly").apply { mkdirs() }
    File(fastOnlyDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("gloriana.kotlin-jvm")
      }
      """.trimIndent(),
    )
    File(fastOnlyDir, "src/test/kotlin/OnlyFastTest.kt").apply {
      parentFile.mkdirs()
      writeText(
        """
        import kotlin.test.Test
        import kotlin.test.assertTrue

        class OnlyFastTest {
          @Test
          fun onlyFastCase() {
            assertTrue(true)
          }
        }
        """.trimIndent(),
      )
    }

    val kmpMixedDir = File(projectDir, "kmpMixed").apply { mkdirs() }
    File(kmpMixedDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("gloriana.kmp-library")
      }

      kotlin {
        android {
          namespace = "dev.marzahn.gloriana.fixture.kmp"
        }
      }
      """.trimIndent(),
    )
    File(kmpMixedDir, "src/commonMain/kotlin/KmpFixtureValue.kt").apply {
      parentFile.mkdirs()
      writeText(
        """
        object KmpFixtureValue {
          fun greeting(): String = "ok"
        }
        """.trimIndent(),
      )
    }
    File(kmpMixedDir, "src/jvmTest/kotlin/KmpTierSampleTest.kt").apply {
      parentFile.mkdirs()
      writeText(
        """
        import org.junit.jupiter.api.Tag
        import kotlin.test.Test
        import kotlin.test.assertEquals

        @Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
        @Retention(AnnotationRetention.RUNTIME)
        @Tag("heavy")
        @Tag("ui")
        annotation class KmpSampleHeavyUi

        class KmpFastSampleTest {
          @Test
          fun fastCase() {
            assertEquals("ok", KmpFixtureValue.greeting())
          }
        }

        @KmpSampleHeavyUi
        class KmpHeavySampleTest {
          @Test
          fun heavyCase() {
            assertEquals("ok", KmpFixtureValue.greeting())
          }
        }
        """.trimIndent(),
      )
    }
  }

  @Test
  fun buildLogicAndLogicTestingDefineMatchingTierTagConstants() {
    val source = File(requireNotNull(System.getProperty("test.heavy.tests.source"))).readText()
    assertTrue(
      source.contains("""const val HEAVY_TAG = "${TestTiers.HEAVY_TAG}""""),
      "Expected HeavyTests.kt to match TestTiers.HEAVY_TAG (${TestTiers.HEAVY_TAG})",
    )
    assertTrue(
      source.contains("""const val JCEF_LIVE_TAG = "${TestTiers.JCEF_LIVE_TAG}""""),
      "Expected HeavyTests.kt to match TestTiers.JCEF_LIVE_TAG (${TestTiers.JCEF_LIVE_TAG})",
    )
  }

  @Test
  fun fastCheckRunsOnlyFastTestsAndExcludesHeavy() {
    val result = runGradle(":mixed:fastCheck", ":kmpMixed:fastTest", "--rerun-tasks")
    assertEquals(TaskOutcome.SUCCESS, result.task(":mixed:fastTest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, result.task(":mixed:fastCheck")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, result.task(":kmpMixed:fastTest")?.outcome)

    val reports = File(projectDir, "mixed/build/test-results/fastTest").listFiles()?.map { it.name }.orEmpty()
    assertTrue(reports.any { it.contains("FastSampleTest") }, "Expected FastSampleTest in $reports")
    assertFalse(reports.any { it.contains("HeavySampleTest") }, "Unexpected HeavySampleTest in $reports")

    val kmpReports = File(projectDir, "kmpMixed/build/test-results/fastTest").listFiles()?.map { it.name }.orEmpty()
    assertTrue(kmpReports.any { it.contains("KmpFastSampleTest") }, "Expected KmpFastSampleTest in $kmpReports")
    assertFalse(kmpReports.any { it.contains("KmpHeavySampleTest") }, "Unexpected KmpHeavySampleTest in $kmpReports")
  }

  @Test
  fun heavyTestRunsOnlyHeavyTestsAndSucceedsWhenModuleHasNone() {
    val result = runGradle(":mixed:heavyTest", ":fastOnly:heavyTest", ":kmpMixed:heavyTest", "--rerun-tasks")
    assertEquals(TaskOutcome.SUCCESS, result.task(":mixed:heavyTest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, result.task(":fastOnly:heavyTest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, result.task(":kmpMixed:heavyTest")?.outcome)

    val reports = File(projectDir, "mixed/build/test-results/heavyTest").listFiles()?.map { it.name }.orEmpty()
    assertTrue(reports.any { it.contains("HeavySampleTest") }, "Expected HeavySampleTest in $reports")
    assertFalse(reports.any { it.contains("FastSampleTest") }, "Unexpected FastSampleTest in $reports")

    val kmpReports = File(projectDir, "kmpMixed/build/test-results/heavyTest").listFiles()?.map { it.name }.orEmpty()
    assertTrue(kmpReports.any { it.contains("KmpHeavySampleTest") }, "Expected KmpHeavySampleTest in $kmpReports")
    assertFalse(kmpReports.any { it.contains("KmpFastSampleTest") }, "Unexpected KmpFastSampleTest in $kmpReports")
  }

  @Test
  fun checkRunsBothFastAndHeavyTests() {
    val result = runGradle(":mixed:check", ":kmpMixed:jvmTest", "--rerun-tasks")
    assertEquals(TaskOutcome.SUCCESS, result.task(":mixed:test")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, result.task(":kmpMixed:jvmTest")?.outcome)

    val reports = File(projectDir, "mixed/build/test-results/test").listFiles()?.map { it.name }.orEmpty()
    assertTrue(reports.any { it.contains("FastSampleTest") }, "Expected FastSampleTest in $reports")
    assertTrue(reports.any { it.contains("HeavySampleTest") }, "Expected HeavySampleTest in $reports")

    val kmpReports = File(projectDir, "kmpMixed/build/test-results/jvmTest").listFiles()?.map { it.name }.orEmpty()
    assertTrue(kmpReports.any { it.contains("KmpFastSampleTest") }, "Expected KmpFastSampleTest in $kmpReports")
    assertTrue(kmpReports.any { it.contains("KmpHeavySampleTest") }, "Expected KmpHeavySampleTest in $kmpReports")
  }

  @Test
  fun androidAppFastCheckCompilesDebugWithoutRelease(@TempDir androidFixtureDir: File) {
    val kotlinVersion = requireNotNull(System.getProperty("test.kotlin.version"))
    val junitVersion = requireNotNull(System.getProperty("test.junit.version"))
    val testMaxHeap = requireNotNull(System.getProperty("test.max.heap"))
    val androidCompileSdk = requireNotNull(System.getProperty("test.android.compile.sdk"))
    val androidMinSdk = requireNotNull(System.getProperty("test.android.min.sdk"))
    val androidTargetSdk = requireNotNull(System.getProperty("test.android.target.sdk"))
    val orchestratorVersion = requireNotNull(System.getProperty("test.androidx.test.orchestrator"))
    val servicesVersion = requireNotNull(System.getProperty("test.androidx.test.services"))

    System.getProperty("test.local.properties")?.let(::File)?.takeIf { it.isFile }?.let {
      it.copyTo(File(androidFixtureDir, "local.properties"), overwrite = true)
    }
    File(androidFixtureDir, "gradle").mkdirs()
    File(androidFixtureDir, "gradle/libs.versions.toml").writeText(
      """
      [versions]
      android-compileSdk = "$androidCompileSdk"
      android-minSdk = "$androidMinSdk"
      android-targetSdk = "$androidTargetSdk"
      androidx-test-orchestrator = "$orchestratorVersion"
      androidx-test-services = "$servicesVersion"
      kotlin = "$kotlinVersion"
      junit = "$junitVersion"
      test-max-heap = "$testMaxHeap"

      [libraries]
      kotlin-stdlib = { module = "org.jetbrains.kotlin:kotlin-stdlib", version.ref = "kotlin" }
      kotlin-test-junit5 = { module = "org.jetbrains.kotlin:kotlin-test-junit5", version.ref = "kotlin" }
      junit-bom = { module = "org.junit:junit-bom", version.ref = "junit" }
      junit-platform-launcher = { module = "org.junit.platform:junit-platform-launcher" }
      androidx-test-orchestrator = { module = "androidx.test:orchestrator", version.ref = "androidx-test-orchestrator" }
      androidx-test-services = { module = "androidx.test.services:test-services", version.ref = "androidx-test-services" }
      """.trimIndent(),
    )
    File(androidFixtureDir, "settings.gradle.kts").writeText(
      """
      rootProject.name = "android-app-tiers-fixture"

      dependencyResolutionManagement {
        repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
        repositories {
          google()
          mavenCentral()
        }
      }
      include(":app")
      """.trimIndent(),
    )
    File(androidFixtureDir, "build.gradle.kts").writeText("plugins { base }\n")
    val appDir = File(androidFixtureDir, "app").apply { mkdirs() }
    File(appDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("gloriana.android-app")
      }

      android {
        namespace = "dev.marzahn.gloriana.fixture.app"
      }
      """.trimIndent(),
    )

    val result = GradleRunner.create()
      .withProjectDir(androidFixtureDir)
      .withPluginClasspath()
      .withArguments(":app:fastCheck", "--dry-run")
      .build()

    val scheduledTasks = result.output.lineSequence()
      .map { it.trim() }
      .filter { it.startsWith(":app:") }
      .map { it.substringBefore(' ') }
      .toSet()

    assertTrue(":app:fastCheck" in scheduledTasks, "Expected :app:fastCheck in $scheduledTasks")
    assertTrue(":app:fastTest" in scheduledTasks, "Expected :app:fastTest in $scheduledTasks")
    assertTrue(":app:testDebugUnitTest" in scheduledTasks, "Expected :app:testDebugUnitTest in $scheduledTasks")
    assertTrue(":app:lint" in scheduledTasks, "Expected :app:lint in $scheduledTasks")
    assertTrue(":app:compileDebugKotlin" in scheduledTasks, "Expected :app:compileDebugKotlin in $scheduledTasks")
    assertFalse(
      ":app:compileReleaseKotlin" in scheduledTasks,
      "Expected :app:compileReleaseKotlin to be skipped in fastCheck, got $scheduledTasks",
    )
  }

  private fun runGradle(vararg args: String) =
    GradleRunner.create()
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withArguments(*args)
      .build()
}
