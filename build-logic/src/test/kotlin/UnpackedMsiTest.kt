import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class UnpackedMsiTest {
  @TempDir
  lateinit var tempDir: File

  private val appFiles = mapOf(
    "Gloriana.exe" to "launcher",
    "app/gloriana.jar" to "classes",
    "app/.jpackage.xml" to "state",
    "runtime/bin/libcef.dll" to "browser",
  )
  private val msiFiles = appFiles - "app/.jpackage.xml" + ("app/.package" to "Gloriana")

  @Test
  fun theFilesOnlyJpackageAddsOrLeavesOutDoNotCount() {
    checkMsiUnpacksToApp(folder("packed", appFiles), folder("unpacked", msiFiles))
  }

  @Test
  fun everyChangedMissingAddedAndMovedFileIsNamed() {
    val brokenMsiFiles = msiFiles - "Gloriana.exe" - "runtime/bin/libcef.dll" +
      mapOf("app/gloriana.jar" to "clashes", "app/extra.jar" to "extra", "runtime/libcef.dll" to "browser")

    val failure = assertFailsWith<IllegalStateException> {
      checkMsiUnpacksToApp(folder("packed", appFiles), folder("unpacked", brokenMsiFiles))
    }

    assertEquals(
      """
      The .msi doesn't unpack to the app that was packed:
      changed: app/gloriana.jar
      only in the app: Gloriana.exe
      only in the app: runtime/bin/libcef.dll
      only in the .msi: app/extra.jar
      only in the .msi: runtime/libcef.dll
      """.trimIndent(),
      failure.message,
    )
  }

  private fun folder(name: String, files: Map<String, String>): File =
    File(tempDir, name).apply {
      files.forEach { (path, content) ->
        File(this, path).apply { parentFile.mkdirs() }.writeText(content)
      }
    }
}
