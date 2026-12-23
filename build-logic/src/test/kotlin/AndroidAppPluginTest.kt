import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AndroidAppPluginTest {
  private lateinit var projectDir: File

  @BeforeAll
  fun setUpFixture(@TempDir tempDir: File) {
    val orchestratorVersion = requireNotNull(System.getProperty("test.androidx.test.orchestrator"))
    val servicesVersion = requireNotNull(System.getProperty("test.androidx.test.services"))

    projectDir = File(tempDir, "android-app-fixture").apply { mkdirs() }
    val localPropertiesFile = System.getProperty("test.local.properties")?.let(::File)?.takeIf { it.isFile }
    val hasLocalSdkDir = localPropertiesFile?.let { file ->
      Properties().apply { file.inputStream().use(::load) }.getProperty("sdk.dir")?.isNotBlank() == true
    } == true
    if (hasLocalSdkDir) {
      localPropertiesFile.copyTo(File(projectDir, "local.properties"), overwrite = true)
    } else {
      val envSdkDir = listOf("ANDROID_HOME", "ANDROID_SDK_ROOT")
        .firstNotNullOfOrNull { System.getenv(it)?.takeIf(String::isNotBlank) }
      require(envSdkDir != null && File(envSdkDir).isDirectory) {
        "AndroidAppPluginTest requires an Android SDK via local.properties (sdk.dir) or ANDROID_HOME / ANDROID_SDK_ROOT"
      }
    }

    File(projectDir, "gradle").mkdirs()
    File(projectDir, "gradle/libs.versions.toml").writeText(
      """
      [versions]
      androidx-test-orchestrator = "$orchestratorVersion"
      androidx-test-services = "$servicesVersion"

      [libraries]
      androidx-test-orchestrator = { module = "androidx.test:orchestrator", version.ref = "androidx-test-orchestrator" }
      androidx-test-services = { module = "androidx.test.services:test-services", version.ref = "androidx-test-services" }
      """.trimIndent(),
    )

    File(projectDir, "settings.gradle.kts").writeText(
      """
      rootProject.name = "android-app-fixture"
      """.trimIndent(),
    )

    File(projectDir, "build.gradle.kts").writeText(
      """
      import com.android.build.gradle.internal.tasks.DeviceProviderInstrumentTestTask

      plugins {
        id("conventions.android-app")
        id("gloriana.android-app") apply false
      }

      android {
        namespace = "dev.marzahn.gloriana.fixture.app"
      }

      val fixtureReport = providers.gradleProperty("fixtureReport")
      tasks.withType<DeviceProviderInstrumentTestTask>().configureEach {
        val report = fixtureReport
        val reportFile = resultsDir.file("TEST-fixture.xml")
        doFirst {
          report.orNull?.let { reportFile.get().asFile.writeText(it) }
          throw GradleException("ORIGINAL_DEVICE_TEST_FAILURE")
        }
      }
      apply(plugin = "gloriana.android-app")
      configurations.configureEach { withDependencies { clear() } }

      tasks.register("printReleaseSigning") {
        val signingConfig = android.buildTypes.getByName("release").signingConfig
        val signingName = signingConfig?.name ?: "none"
        val storePath = signingConfig?.storeFile?.absolutePath ?: "none"
        val keyAlias = signingConfig?.keyAlias ?: "none"
        doLast {
          println("RELEASE_SIGNING_NAME=${'$'}signingName")
          println("RELEASE_SIGNING_STORE=${'$'}storePath")
          println("RELEASE_SIGNING_ALIAS=${'$'}keyAlias")
        }
      }
      """.trimIndent(),
    )
  }

  @Test
  fun assembleReleaseSchedulesLintReleaseWithoutLintVital() {
    val tasks = scheduledTasks("assembleRelease", "--dry-run")
    val lintVitalTasks = tasks.filter { it.contains("lintVital", ignoreCase = true) }

    assertTrue(":lintRelease" in tasks, "Expected :lintRelease in $tasks")
    assertTrue(
      lintVitalTasks.isEmpty(),
      "Expected assembleRelease to schedule no lintVital tasks, got $lintVitalTasks",
    )
  }

  @Test
  fun explicitLintTaskRemainsScheduled() {
    val tasks = scheduledTasks("lint", "--dry-run")

    assertTrue(":lint" in tasks, "Expected :lint in $tasks")
    assertTrue(
      tasks.any { it.startsWith(":lintAnalyze") },
      "Expected a :lintAnalyze* task in $tasks",
    )
  }

  @Test
  fun releaseBuildConfiguresWithSingleSharedSigningConfigWhenEnvVarsAreSet() {
    val keystoreFile = File(projectDir, "release.keystore")
    val output = runPrintReleaseSigning(signingEnv(keystoreFile.absolutePath))

    assertContains(output, "RELEASE_SIGNING_NAME=release")
    assertContains(output, "RELEASE_SIGNING_STORE=${keystoreFile.absolutePath}")
    assertContains(output, "RELEASE_SIGNING_ALIAS=release-key")
  }

  @Test
  fun releaseBuildResolvesRelativeKeystorePathAgainstProjectDir() {
    val relativeKeystorePath = "keys/release.keystore"
    val expectedKeystoreFile = File(projectDir.canonicalFile, relativeKeystorePath)
    val output = runPrintReleaseSigning(signingEnv(relativeKeystorePath))

    assertContains(output, "RELEASE_SIGNING_NAME=release")
    assertContains(output, "RELEASE_SIGNING_STORE=${expectedKeystoreFile.absolutePath}")
    assertContains(output, "RELEASE_SIGNING_ALIAS=release-key")
  }

  @Test
  fun releaseBuildConfiguresUnsignedWhenNoSigningEnvVarsAreSet() {
    val output = runPrintReleaseSigning(emptyMap())

    assertContains(output, "RELEASE_SIGNING_NAME=none")
  }

  @Test
  fun failedDeviceTestIsNamedOnlyInTheRunThatReportedIt() {
    val appBuildTasks = scheduledTasks("connectedDebugAndroidTest", "--dry-run") -
      setOf(":connectedDebugAndroidTest", ":reportDeviceTestFailures")
    val deviceTestArguments = listOf("connectedDebugAndroidTest", "--configuration-cache") +
      appBuildTasks.flatMap { listOf("--exclude-task", it) }
    listOf("debug", "androidTest/debug").forEach { File(projectDir, "build/outputs/apk/$it").mkdirs() }
    val report =
      "<testsuites><testsuite><testcase name=\"launches\" classname=\"dev.marzahn.gloriana.android.LaunchTest\">" +
        "<failure>java.lang.AssertionError: secret chat text\n" +
        "\tat dev.marzahn.gloriana.android.LaunchTest.launches(LaunchTest.kt:42)</failure></testcase></testsuite></testsuites>"

    val reportedRun = failDeviceTests(deviceTestArguments + "-PfixtureReport=$report")
    assertContains(
      reportedRun,
      "Device test failure: dev.marzahn.gloriana.android.LaunchTest#launches (java.lang.AssertionError) at LaunchTest.kt:42",
    )
    assertFalse(reportedRun.contains("secret chat text"))

    val runWithoutReport = failDeviceTests(deviceTestArguments)
    assertContains(runWithoutReport, "Reusing configuration cache.")
    assertTrue(File(projectDir, "build").walk().any { it.name == "TEST-fixture.xml" })
    assertFalse(runWithoutReport.contains("Device test failure:"))
  }

  private fun failDeviceTests(arguments: List<String>): String {
    val result = GradleRunner.create()
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withArguments(arguments)
      .buildAndFail()

    assertContains(result.output, "ORIGINAL_DEVICE_TEST_FAILURE")
    assertEquals(TaskOutcome.FAILED, result.task(":connectedDebugAndroidTest")?.outcome)
    assertEquals(TaskOutcome.SUCCESS, result.task(":reportDeviceTestFailures")?.outcome)
    return result.output
  }

  private fun signingEnv(keystorePath: String): Map<String, String> = mapOf(
    "ANDROID_KEYSTORE_FILE" to keystorePath,
    "ANDROID_KEYSTORE_PASSWORD" to "store-pass",
    "ANDROID_KEY_ALIAS" to "release-key",
    "ANDROID_KEY_PASSWORD" to "key-pass",
  )

  private fun runPrintReleaseSigning(extraEnv: Map<String, String>): String {
    val env = System.getenv()
      .filterKeys { it !in SIGNING_ENV_VARS }
      .plus(extraEnv)

    return GradleRunner.create()
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withEnvironment(env)
      .withArguments("printReleaseSigning")
      .build()
      .output
  }

  private fun scheduledTasks(vararg args: String): Set<String> =
    GradleRunner.create()
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withArguments(*args)
      .build()
      .output
      .lineSequence()
      .map { it.trim() }
      .filter { it.startsWith(":") }
      .map { it.substringBefore(' ') }
      .toSet()

  private companion object {
    val SIGNING_ENV_VARS = setOf(
      "ANDROID_KEYSTORE_FILE",
      "ANDROID_KEYSTORE_PASSWORD",
      "ANDROID_KEY_ALIAS",
      "ANDROID_KEY_PASSWORD",
    )
  }
}
