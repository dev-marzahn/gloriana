import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertTrue

class JbrPluginTest {
  @Test
  fun jbrPluginInstallsExecutableAndReusesConfigurationCache(@TempDir tempDir: File) {
    val versionSpec = "0.0.0-test-${UUID.randomUUID().toString().substring(0, 8)}"
    val testKitDir = File(tempDir, "testkit-home").apply { mkdirs() }
    val cacheDir = File(testKitDir, "gloriana-jbr").apply { mkdirs() }
    val platform = JbrPlatform.fromSystem()
    val projectDir = createFixtureProject(
      tempDir = tempDir,
      cacheDir = cacheDir,
      versionSpec = versionSpec,
      platform = platform,
      buildScript = """
        import org.gradle.api.provider.Provider
        import org.gradle.api.reflect.TypeOf

        plugins {
          id 'org.jetbrains.kotlin.jvm'
          id 'gloriana.jcef'
        }

        def installed = extensions.getByType(new TypeOf<Provider<JbrLayout>>() {}).get()
        def out = layout.buildDirectory.file('jbr-executable.txt').get().asFile
        out.parentFile.mkdirs()
        out.text = installed.javaExecutable.absolutePath

        tasks.register('runStub', JavaExec) {
          mainClass.set('StubMain')
        }
      """.trimIndent(),
    )

    val firstRun = GradleRunner.create()
      .withDebug(true)
      .withTestKitDir(testKitDir)
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withArguments("runStub", "--configuration-cache")
      .build()

    assertTrue(firstRun.output.contains("Configuration cache entry stored."))
    val reportedPath = File(projectDir, "build/jbr-executable.txt").readText()
    assertTrue(File(reportedPath).isFile, "Expected JBR executable to exist at $reportedPath")

    val secondRun = GradleRunner.create()
      .withDebug(true)
      .withTestKitDir(testKitDir)
      .withProjectDir(projectDir)
      .withPluginClasspath()
      .withArguments("runStub", "--configuration-cache")
      .build()

    assertTrue(secondRun.output.contains("Configuration cache entry reused."))
  }

  private fun createFixtureProject(
    tempDir: File,
    cacheDir: File,
    versionSpec: String,
    platform: JbrPlatform,
    buildScript: String,
  ): File {
    val stubArchive = createStubJbrArchive(tempDir, cacheDir, versionSpec, platform)
    val sha512 = JbrProvisioner.sha512Hex(stubArchive)

    val projectDir = File(tempDir, "project").apply { mkdirs() }
    File(projectDir, "gradle").mkdirs()
    File(projectDir, "gradle/libs.versions.toml").writeText(
      """
      [versions]
      jbr = "$versionSpec"
      jbr-sha512-mac-arm64 = "$sha512"
      jbr-sha512-mac-x64 = "$sha512"
      jbr-sha512-linux-x64 = "$sha512"
      jbr-sha512-windows-x64 = "$sha512"
      """.trimIndent(),
    )
    File(projectDir, "settings.gradle").writeText(
      """
      rootProject.name = 'jbr-test'
      """.trimIndent(),
    )
    File(projectDir, "build.gradle").writeText(buildScript)
    return projectDir
  }

  private fun createStubJbrArchive(
    workDir: File,
    cacheDir: File,
    versionSpec: String,
    platform: JbrPlatform,
  ): File {
    val placeholder = JbrArtifact.fromCatalog(versionSpec, platform, "a".repeat(128))
    val archiveFile = File(cacheDir, placeholder.archiveName)
    val stagingRoot = File(workDir, "staging/${placeholder.directoryName}")
    val javaHome = JbrProvisioner.resolveJavaHome(stagingRoot, platform)
    val javaExec = JbrProvisioner.resolveJavaExecutable(javaHome, platform)
    javaExec.parentFile.mkdirs()
    javaExec.writeText(if (platform.isWindows) "@echo off\r\n" else "#!/bin/sh\nexit 0\n")
    javaExec.setExecutable(true, false)

    val jmodFile = File(javaHome, "jmods/jcef.jmod")
    jmodFile.parentFile.mkdirs()
    ZipOutputStream(jmodFile.outputStream()).use { zip ->
      zip.putNextEntry(ZipEntry("classes/org/cef/CefApp.class"))
      zip.write(byteArrayOf(1, 2, 3))
      zip.closeEntry()
    }

    if (platform.archiveExtension == "zip") {
      ZipOutputStream(archiveFile.outputStream()).use { zip ->
        stagingRoot.walkTopDown().filter { it.isFile }.forEach { file ->
          val rel = file.relativeTo(stagingRoot.parentFile).invariantSeparatorsPath
          zip.putNextEntry(ZipEntry(rel))
          file.inputStream().use { it.copyTo(zip) }
          zip.closeEntry()
        }
      }
    } else {
      val process = ProcessBuilder(
        "tar",
        "-czf",
        archiveFile.absolutePath,
        "-C",
        stagingRoot.parentFile.absolutePath,
        placeholder.directoryName,
      ).inheritIO().start()
      check(process.waitFor() == 0) { "tar failed creating stub JBR archive" }
    }
    return archiveFile
  }
}
