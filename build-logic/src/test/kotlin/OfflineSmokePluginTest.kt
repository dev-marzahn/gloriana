import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

private const val GUARD = ":checkSmokeManifestIsOffline"
private const val MANIFEST_IN_THE_APK = ":processSmokeManifestForPackage"

class OfflineSmokePluginTest {
  @TempDir
  lateinit var projectDir: File

  @BeforeEach
  fun setUpAppThatUsesTheNetwork() {
    useLocalAndroidSdkIn(projectDir)
    File(projectDir, "settings.gradle.kts").writeText("""rootProject.name = "offline-smoke-fixture"""")
    File(projectDir, "gradle.properties").writeText("kotlin.stdlib.default.dependency=false")
    File(projectDir, "build.gradle.kts").writeText(
      """
      plugins {
        id("conventions.android-app")
        id("conventions.android-smoke")
        id("gloriana.offline-smoke")
      }

      android {
        namespace = "dev.marzahn.gloriana.fixture.app"
      }
      """.trimIndent(),
    )
    writeManifest("main", """<uses-permission android:name="android.permission.INTERNET"/>""")
  }

  @Test
  fun aSmokeBuildThatAsksForTheNetworkNeverReachesItsApk() {
    val result = manifestBuild().buildAndFail()

    assertEquals(TaskOutcome.FAILED, result.task(GUARD)?.outcome, result.output)
    assertContains(result.output, "it asks for [android.permission.INTERNET]")
  }

  @Test
  fun aSmokeBuildThatDropsThePermissionIsPackaged() {
    writeManifest("smoke", """<uses-permission android:name="android.permission.INTERNET" tools:node="remove"/>""")

    val result = manifestBuild().build()

    assertEquals(TaskOutcome.SUCCESS, result.task(GUARD)?.outcome, result.output)
  }

  private fun manifestBuild(): GradleRunner = GradleRunner.create()
    .withProjectDir(projectDir)
    .withPluginClasspath()
    .withArguments(MANIFEST_IN_THE_APK)

  private fun writeManifest(sourceSet: String, permission: String) {
    File(projectDir, "src/$sourceSet").mkdirs()
    File(projectDir, "src/$sourceSet/AndroidManifest.xml").writeText(
      """
      <manifest xmlns:android="http://schemas.android.com/apk/res/android" xmlns:tools="http://schemas.android.com/tools">
        $permission
      </manifest>
      """.trimIndent(),
    )
  }
}
