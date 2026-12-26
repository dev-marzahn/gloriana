import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class PackagedJcefTest {
  private val libraries = mapOf(
    JbrPlatform.LinuxX64 to "Gloriana/lib/runtime/lib/libcef.so",
    JbrPlatform.WindowsX64 to "Gloriana/runtime/bin/libcef.dll",
    JbrPlatform.MacArm64 to "Gloriana.app/Contents/runtime/Contents/Frameworks/cef_server.app",
    JbrPlatform.MacX64 to "Gloriana.app/Contents/runtime/Contents/Frameworks/cef_server.app",
  )

  @Test
  fun anAppWithoutItsJcefLibraryIsRefusedByName(@TempDir tempDir: File) {
    libraries.forEach { (platform, path) ->
      val appsDir = File(tempDir, platform.name)
      val library = File(appsDir, path)
      library.parentFile.mkdirs()

      val failure = assertFailsWith<IllegalStateException>(platform.name) { checkAppsHaveJcef(appsDir, platform) }
      assertContains(failure.message.orEmpty(), library.path)

      library.mkdirs()
      checkAppsHaveJcef(appsDir, platform)
    }
  }

  @Test
  fun aBuildThatPackagedNoAppIsRefused(@TempDir tempDir: File) {
    assertFailsWith<IllegalStateException> { checkAppsHaveJcef(tempDir, JbrPlatform.LinuxX64) }
  }
}
