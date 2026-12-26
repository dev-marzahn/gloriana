import org.gradle.kotlin.dsl.newInstance
import org.gradle.process.ExecOperations
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

interface InjectedExecOperations {
  @get:Inject
  val execOperations: ExecOperations
}

class JbrRuntimeTest {
  private val sampleSha512 = "a".repeat(128)

  @Test
  fun platformResolutionMapsAllFourTargetsAndRejectsUnknown() {
    assertEquals(JbrPlatform.MacArm64, JbrPlatform.fromSystem("Mac OS X", "aarch64"))
    assertEquals(JbrPlatform.MacArm64, JbrPlatform.fromSystem("Mac OS X", "arm64"))
    assertEquals(JbrPlatform.MacX64, JbrPlatform.fromSystem("Mac OS X", "x86_64"))
    assertEquals(JbrPlatform.LinuxX64, JbrPlatform.fromSystem("Linux", "amd64"))
    assertEquals(JbrPlatform.WindowsX64, JbrPlatform.fromSystem("Windows 11", "amd64"))
    assertFailsWith<IllegalStateException> {
      JbrPlatform.fromSystem("Linux", "aarch64")
    }
  }

  @Test
  fun catalogSpecDoesNotRequireDuplicateHardcodedPin() {
    val artifact = JbrArtifact.fromCatalog("25.0.6.0-b700.1", JbrPlatform.MacArm64, sampleSha512)
    assertEquals(
      "https://cache-redirector.jetbrains.com/intellij-jbr/jbrsdk_jcef-25.0.6.0-osx-aarch64-b700.1.tar.gz",
      artifact.downloadUrl,
    )
    assertFailsWith<IllegalArgumentException> {
      JbrArtifact.fromCatalog("invalid-without-separator", JbrPlatform.LinuxX64, "short")
    }
  }

  @Test
  fun sha512VerificationPassesOnMatchAndFailsOnMismatch(@TempDir tempDir: File) {
    val sample = File(tempDir, "sample.bin").apply { writeText("gloriana-jbr") }
    val digest = JbrProvisioner.sha512Hex(sample)
    JbrProvisioner.verifySha512(sample, digest)
    assertFailsWith<IllegalStateException> {
      JbrProvisioner.verifySha512(sample, "0".repeat(128))
    }
  }

  @Test
  fun extractJcefApiJarKeepsClassesAndDropsModuleInfo(@TempDir tempDir: File) {
    val jmod = File(tempDir, "jcef.jmod")
    ZipOutputStream(jmod.outputStream()).use { zip ->
      zip.putNextEntry(ZipEntry("classes/org/cef/CefApp.class"))
      zip.write(byteArrayOf(1, 2, 3))
      zip.closeEntry()
      zip.putNextEntry(ZipEntry("classes/module-info.class"))
      zip.write(byteArrayOf(4, 5, 6))
      zip.closeEntry()
      zip.putNextEntry(ZipEntry("lib/libjcef.so"))
      zip.write(byteArrayOf(7, 8, 9))
      zip.closeEntry()
    }
    val apiJar = File(tempDir, "jcef-api.jar")
    JbrProvisioner.extractJcefApiJar(jmod, apiJar)

    ZipFile(apiJar).use { jar ->
      val names = jar.entries().toList().map { it.name }
      assertEquals(listOf("org/cef/CefApp.class"), names)
    }
  }

  @Test
  fun copyIntoRuntimeCopiesLinuxAndWindowsCefPayloads(@TempDir tempDir: File) {
    val linuxJbr = File(tempDir, "linux-jbr")
    val linuxLib = File(linuxJbr, "lib").apply { mkdirs() }
    File(linuxLib, "libcef.so").writeText("cef")
    File(linuxLib, "chrome_100_percent.pak").writeText("pak")
    File(linuxLib, "v8_context_snapshot.bin").writeText("bin")
    File(linuxLib, "locales").apply { mkdirs() }
    File(linuxLib, "locales/en-US.pak").writeText("locale")
    File(linuxLib, "unrelated.txt").writeText("skip")

    val linuxRuntime = File(tempDir, "linux-runtime")
    JbrNativeFiles.copyIntoRuntime(linuxJbr, linuxRuntime, JbrPlatform.LinuxX64)

    assertTrue(File(linuxRuntime, "lib/libcef.so").isFile)
    assertTrue(File(linuxRuntime, "lib/chrome_100_percent.pak").isFile)
    assertTrue(File(linuxRuntime, "lib/v8_context_snapshot.bin").isFile)
    assertTrue(File(linuxRuntime, "lib/locales/en-US.pak").isFile)
    assertFalse(File(linuxRuntime, "lib/unrelated.txt").exists())

    val windowsJbr = File(tempDir, "win-jbr")
    val windowsBin = File(windowsJbr, "bin").apply { mkdirs() }
    File(windowsBin, "libcef.dll").writeText("cef")
    File(windowsBin, "jcef_helper.exe").writeText("helper")
    File(windowsBin, "icudtl.dat").writeText("icu")

    val windowsRuntime = File(tempDir, "win-runtime")
    JbrNativeFiles.copyIntoRuntime(windowsJbr, windowsRuntime, JbrPlatform.WindowsX64)

    assertTrue(File(windowsRuntime, "bin/libcef.dll").isFile)
    assertTrue(File(windowsRuntime, "bin/jcef_helper.exe").isFile)
    assertTrue(File(windowsRuntime, "bin/icudtl.dat").isFile)
  }

  @Test
  fun ensureInstalledExtractsVerifiedArchiveAndDeletesArchive(@TempDir tempDir: File) {
    val (layout, archive) = createWindowsStubArchive(tempDir)

    val installed = JbrProvisioner.ensureInstalled(tempDir, layout, gradleExecOperations(tempDir))

    assertEquals(layout, installed)
    assertTrue(installed.javaExecutable.isFile)
    assertFalse(archive.exists())
  }

  @Test
  fun ensureInstalledSkipsExtractionWhenExecutableExists(@TempDir tempDir: File) {
    val layout = JbrProvisioner.layout(tempDir, "25.0.5.1-b635.117", sampleSha512, JbrPlatform.WindowsX64)
    layout.javaExecutable.parentFile.mkdirs()
    layout.javaExecutable.writeText("existing")
    val corruptArchive = File(tempDir, layout.artifact.archiveName).apply { writeText("corrupt") }

    val installed = JbrProvisioner.ensureInstalled(tempDir, layout, gradleExecOperations(tempDir))

    assertEquals(layout, installed)
    assertEquals("existing", installed.javaExecutable.readText())
    assertTrue(corruptArchive.exists())
  }

  private fun gradleExecOperations(projectDir: File): ExecOperations =
    ProjectBuilder.builder().withProjectDir(projectDir).build()
      .objects.newInstance<InjectedExecOperations>().execOperations

  private fun createWindowsStubArchive(cacheDir: File): Pair<JbrLayout, File> {
    val versionSpec = "25.0.5.1-b635.117"
    val placeholder = JbrArtifact.fromCatalog(versionSpec, JbrPlatform.WindowsX64, sampleSha512)
    val archiveFile = File(cacheDir, placeholder.archiveName)
    ZipOutputStream(archiveFile.outputStream()).use { zip ->
      zip.putNextEntry(ZipEntry("${placeholder.directoryName}/bin/java.exe"))
      zip.write(byteArrayOf(1, 2, 3))
      zip.closeEntry()
    }
    val sha512 = JbrProvisioner.sha512Hex(archiveFile)
    val layout = JbrProvisioner.layout(cacheDir, versionSpec, sha512, JbrPlatform.WindowsX64)
    return layout to archiveFile
  }
}
