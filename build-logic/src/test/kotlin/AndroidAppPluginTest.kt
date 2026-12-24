import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AndroidAppPluginTest {
  private lateinit var projectDir: File

  @BeforeAll
  fun setUpFixture(@TempDir tempDir: File) {
    val orchestratorVersion = requireNotNull(System.getProperty("test.androidx.test.orchestrator"))
    val servicesVersion = requireNotNull(System.getProperty("test.androidx.test.services"))

    projectDir = File(tempDir, "android-app-fixture").apply { mkdirs() }
    useLocalAndroidSdkIn(projectDir)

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
      plugins {
        id("conventions.android-app")
        id("gloriana.android-app")
      }

      android {
        namespace = "dev.marzahn.gloriana.fixture.app"
      }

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
  fun deviceTestTaskCarriesAWatchdogTheConfigurationCacheCanStore() {
    val appBuildTasks = scheduledTasks("connectedDebugAndroidTest", "--dry-run") - ":connectedDebugAndroidTest"
    val withoutAppBuild = appBuildTasks.flatMap { listOf("--exclude-task", it) }

    val stored = deviceTestDryRun(watchdogSeconds = "600", withoutAppBuild).build()
    assertContains(stored.output, "Configuration cache entry stored.")

    val refused = deviceTestDryRun(watchdogSeconds = "bogus", withoutAppBuild).buildAndFail()
    assertContains(refused.output, "$WATCHDOG_SECONDS_PROPERTY must be a non-negative integer, got 'bogus'")
  }

  private fun deviceTestDryRun(watchdogSeconds: String, extraArguments: List<String>): GradleRunner =
    GradleRunner.create()
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withArguments(
        listOf(
          "connectedDebugAndroidTest",
          "--dry-run",
          "--configuration-cache",
          "-P$WATCHDOG_SECONDS_PROPERTY=$watchdogSeconds",
        ) + extraArguments,
      )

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
