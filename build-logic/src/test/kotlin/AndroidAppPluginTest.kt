import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Properties
import kotlin.test.Test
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
      plugins {
        id("conventions.android-app")
        id("gloriana.android-app")
      }

      android {
        namespace = "dev.marzahn.gloriana.fixture.app"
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
}
