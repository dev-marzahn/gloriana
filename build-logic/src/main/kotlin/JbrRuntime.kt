import org.gradle.api.Action
import org.gradle.api.DefaultTask
import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.io.RandomAccessFile
import java.io.Serializable
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val JBR_BASE_URL = "https://cache-redirector.jetbrains.com/intellij-jbr/"
private const val JBR_CONNECT_TIMEOUT_SECONDS = 30L
private const val JBR_READ_TIMEOUT_SECONDS = 300L
private const val JMOD_CLASSES_PREFIX = "classes/"
private const val MODULE_INFO_CLASS = "classes/module-info.class"
private const val JCEF_JMOD_PATH = "jmods/jcef.jmod"
private const val SHA512_HEX_LENGTH = 128

enum class JbrPlatform(
  val archivePlatform: String,
  val archiveExtension: String,
  val catalogSha512Key: String,
  val isMac: Boolean,
  val isWindows: Boolean,
) {
  MacArm64("osx-aarch64", "tar.gz", "jbr-sha512-mac-arm64", isMac = true, isWindows = false),
  MacX64("osx-x64", "tar.gz", "jbr-sha512-mac-x64", isMac = true, isWindows = false),
  LinuxX64("linux-x64", "tar.gz", "jbr-sha512-linux-x64", isMac = false, isWindows = false),
  WindowsX64("windows-x64", "zip", "jbr-sha512-windows-x64", isMac = false, isWindows = true),
  ;

  companion object {
    fun fromSystem(
      osName: String = System.getProperty("os.name").orEmpty(),
      osArch: String = System.getProperty("os.arch").orEmpty(),
    ): JbrPlatform {
      val os = osName.lowercase()
      val arch = osArch.lowercase()
      val isArm64 = arch == "aarch64" || arch == "arm64"
      val isX64 = arch == "amd64" || arch == "x86_64" || arch == "x64"
      return when {
        os.contains("mac") && isArm64 -> MacArm64
        os.contains("mac") && isX64 -> MacX64
        os.contains("linux") && isX64 -> LinuxX64
        os.contains("win") && isX64 -> WindowsX64
        else -> error("Unsupported desktop platform for JBR: os=$osName arch=$osArch")
      }
    }
  }
}

data class JbrArtifact(
  val platform: JbrPlatform,
  val version: String,
  val build: String,
  val sha512: String,
) : Serializable {
  val directoryName: String
    get() = "jbrsdk_jcef-$version-${platform.archivePlatform}-$build"

  val archiveName: String
    get() = "$directoryName.${platform.archiveExtension}"

  val downloadUrl: String
    get() = "$JBR_BASE_URL$archiveName"

  companion object {
    fun fromCatalog(spec: String, platform: JbrPlatform, sha512: String): JbrArtifact {
      val separator = spec.lastIndexOf('-')
      require(separator > 0 && separator < spec.lastIndex) { "Invalid JBR version spec: $spec" }
      require(sha512.length == SHA512_HEX_LENGTH && sha512.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
        "Invalid JBR SHA-512 checksum for ${platform.catalogSha512Key}"
      }
      return JbrArtifact(
        platform = platform,
        version = spec.substring(0, separator),
        build = spec.substring(separator + 1),
        sha512 = sha512,
      )
    }
  }
}

data class JbrLayout(
  val platform: JbrPlatform,
  val artifact: JbrArtifact,
  val rootDir: File,
  val javaHome: File,
  val javaExecutable: File,
) : Serializable {
  val jcefJmod: File
    get() = File(javaHome, JCEF_JMOD_PATH)
}

object JbrProvisioner {
  val JcefJvmArgs: List<String> = listOf(
    "--add-modules=jcef",
    "--enable-native-access=jcef",
    "--enable-native-access=ALL-UNNAMED",
  )

  fun layout(
    cacheBaseDir: File,
    versionSpec: String,
    sha512: String,
    platform: JbrPlatform = JbrPlatform.fromSystem(),
  ): JbrLayout {
    val artifact = JbrArtifact.fromCatalog(versionSpec, platform, sha512)
    val rootDir = File(cacheBaseDir, artifact.directoryName)
    val javaHome = resolveJavaHome(rootDir, platform)
    val javaExecutable = resolveJavaExecutable(javaHome, platform)
    return JbrLayout(
      platform = platform,
      artifact = artifact,
      rootDir = rootDir,
      javaHome = javaHome,
      javaExecutable = javaExecutable,
    )
  }

  fun ensureInstalled(cacheBaseDir: File, layout: JbrLayout): JbrLayout {
    if (layout.javaExecutable.isFile) return layout
    return synchronized(this) {
      if (layout.javaExecutable.isFile) return@synchronized layout
      cacheBaseDir.mkdirs()
      val lockFile = File(cacheBaseDir, "${layout.artifact.directoryName}.lock")
      RandomAccessFile(lockFile, "rw").use { raf ->
        raf.channel.lock().use {
          if (!layout.javaExecutable.isFile) {
            val archive = ensureArchive(cacheBaseDir, layout.artifact)
            extractArchive(archive, layout.rootDir, layout.platform)
            archive.delete()
          }
          check(layout.javaExecutable.isFile) {
            "Provisioned JBR is missing java executable at ${layout.javaExecutable.absolutePath}"
          }
          layout
        }
      }
    }
  }

  internal fun resolveJavaHome(rootDir: File, platform: JbrPlatform): File =
    if (platform.isMac) File(rootDir, "Contents/Home") else rootDir

  internal fun resolveJavaExecutable(javaHome: File, platform: JbrPlatform): File =
    File(javaHome, if (platform.isWindows) "bin/java.exe" else "bin/java")

  internal fun sha512Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-512")
    file.inputStream().buffered().use { input ->
      val buffer = ByteArray(8192)
      while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        digest.update(buffer, 0, read)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }

  internal fun verifySha512(file: File, expectedSha512: String) {
    val actual = sha512Hex(file)
    check(actual.equals(expectedSha512, ignoreCase = true)) {
      "SHA-512 mismatch for ${file.name}: expected $expectedSha512, got $actual"
    }
  }

  internal fun extractJcefApiJar(jmodFile: File, outputJar: File) {
    require(jmodFile.isFile) { "jcef.jmod not found at ${jmodFile.absolutePath}" }
    outputJar.parentFile?.mkdirs()
    val tempJar = File(outputJar.parentFile, "${outputJar.name}.tmp")
    ZipFile(jmodFile).use { jmod ->
      ZipOutputStream(tempJar.outputStream().buffered()).use { jar ->
        val entries = jmod.entries()
        while (entries.hasMoreElements()) {
          val entry = entries.nextElement()
          if (entry.isDirectory || !entry.name.startsWith(JMOD_CLASSES_PREFIX) || entry.name == MODULE_INFO_CLASS) {
            continue
          }
          val className = entry.name.removePrefix(JMOD_CLASSES_PREFIX)
          jar.putNextEntry(ZipEntry(className).apply { time = entry.time })
          jmod.getInputStream(entry).use { it.copyTo(jar) }
          jar.closeEntry()
        }
      }
    }
    Files.move(tempJar.toPath(), outputJar.toPath(), StandardCopyOption.REPLACE_EXISTING)
  }

  private fun ensureArchive(cacheBaseDir: File, artifact: JbrArtifact): File {
    val archive = File(cacheBaseDir, artifact.archiveName)
    if (archive.isFile) {
      if (sha512Hex(archive).equals(artifact.sha512, ignoreCase = true)) {
        return archive
      }
      archive.delete()
    }
    val temp = File(cacheBaseDir, "${artifact.archiveName}.download")
    temp.delete()
    val client = HttpClient.newBuilder()
      .followRedirects(HttpClient.Redirect.NORMAL)
      .connectTimeout(Duration.ofSeconds(JBR_CONNECT_TIMEOUT_SECONDS))
      .build()
    val request = HttpRequest.newBuilder(URI.create(artifact.downloadUrl))
      .timeout(Duration.ofSeconds(JBR_READ_TIMEOUT_SECONDS))
      .GET()
      .build()
    val response = client.send(request, HttpResponse.BodyHandlers.ofFile(temp.toPath()))
    if (response.statusCode() !in 200..299) {
      temp.delete()
      error("Failed to download ${artifact.downloadUrl}: HTTP ${response.statusCode()}")
    }
    try {
      verifySha512(temp, artifact.sha512)
    } catch (failure: Throwable) {
      temp.delete()
      throw failure
    }
    Files.move(temp.toPath(), archive.toPath(), StandardCopyOption.REPLACE_EXISTING)
    return archive
  }

  private fun extractArchive(archive: File, destination: File, platform: JbrPlatform) {
    val tempDir = File(destination.parentFile, "${destination.name}.extracting")
    tempDir.deleteRecursively()
    tempDir.mkdirs()
    try {
      if (platform.archiveExtension == "zip") {
        extractZipStripRoot(archive, tempDir)
      } else {
        val process = ProcessBuilder("tar", "-xzf", archive.absolutePath, "-C", tempDir.absolutePath, "--strip-components=1")
          .inheritIO()
          .start()
        val exitCode = process.waitFor()
        check(exitCode == 0) { "tar failed extracting ${archive.name} with exit code $exitCode" }
      }
      destination.deleteRecursively()
      Files.move(tempDir.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
    } catch (failure: Throwable) {
      tempDir.deleteRecursively()
      throw failure
    }
  }

  private fun extractZipStripRoot(archive: File, destination: File) {
    val destRoot = destination.toPath().normalize()
    ZipInputStream(archive.inputStream().buffered()).use { zip ->
      while (true) {
        val entry = zip.nextEntry ?: break
        val slash = entry.name.indexOf('/')
        val relative = if (slash >= 0) entry.name.substring(slash + 1) else ""
        if (relative.isEmpty()) continue
        val target = destRoot.resolve(relative).normalize()
        check(target.startsWith(destRoot)) { "Zip entry escapes destination: ${entry.name}" }
        if (entry.isDirectory) {
          Files.createDirectories(target)
        } else {
          Files.createDirectories(target.parent)
          Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING)
        }
      }
    }
  }
}

abstract class EnsureJbrInstalled : ValueSource<JbrLayout, EnsureJbrInstalled.Parameters> {
  interface Parameters : ValueSourceParameters {
    val cacheBaseDir: DirectoryProperty
    val versionSpec: Property<String>
    val sha512: Property<String>
    val platformName: Property<String>
  }

  override fun obtain(): JbrLayout {
    val cacheDir = parameters.cacheBaseDir.get().asFile
    val layout = JbrProvisioner.layout(
      cacheBaseDir = cacheDir,
      versionSpec = parameters.versionSpec.get(),
      sha512 = parameters.sha512.get(),
      platform = JbrPlatform.valueOf(parameters.platformName.get()),
    )
    return JbrProvisioner.ensureInstalled(cacheDir, layout)
  }
}

abstract class ExtractJcefApiJarTask : DefaultTask() {
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val jcefJmod: RegularFileProperty

  @get:OutputFile
  abstract val jcefApiJar: RegularFileProperty

  @TaskAction
  fun run() {
    JbrProvisioner.extractJcefApiJar(jcefJmod.get().asFile, jcefApiJar.get().asFile)
  }
}

object JbrNativeFiles {
  private val linuxExactFiles = setOf(
    "libcef.so",
    "jcef_helper",
    "chrome-sandbox",
    "libEGL.so",
    "libGLESv2.so",
    "libvk_swiftshader.so",
    "libvulkan.so.1",
    "vk_swiftshader_icd.json",
    "icudtl.dat",
  )

  private val windowsExactFiles = setOf(
    "libcef.dll",
    "chrome_elf.dll",
    "jcef_helper.exe",
    "d3dcompiler_47.dll",
    "dxcompiler.dll",
    "dxil.dll",
    "libEGL.dll",
    "libGLESv2.dll",
    "vk_swiftshader.dll",
    "vk_swiftshader_icd.json",
    "icudtl.dat",
  )

  fun copyIntoRuntime(jbrRoot: File, runtimeDir: File, platform: JbrPlatform) {
    when (platform) {
      JbrPlatform.LinuxX64 -> copyDirectorySubset(
        sourceDir = File(jbrRoot, "lib"),
        targetDir = File(runtimeDir, "lib"),
        exactNames = linuxExactFiles,
      )
      JbrPlatform.WindowsX64 -> copyDirectorySubset(
        sourceDir = File(jbrRoot, "bin"),
        targetDir = File(runtimeDir, "bin"),
        exactNames = windowsExactFiles,
      )
      JbrPlatform.MacArm64,
      JbrPlatform.MacX64,
      -> Unit
    }
  }

  fun copyMacFrameworksIntoApp(jbrRoot: File, appBundleDir: File) {
    val source = File(jbrRoot, "Contents/Frameworks/cef_server.app")
    require(source.isDirectory) { "Expected cef_server.app at ${source.absolutePath}" }
    val targetFrameworks = File(appBundleDir, "Contents/runtime/Contents/Frameworks")
    targetFrameworks.mkdirs()
    val target = File(targetFrameworks, "cef_server.app")
    target.deleteRecursively()
    val process = ProcessBuilder("cp", "-a", source.absolutePath, target.absolutePath)
      .inheritIO()
      .start()
    val exitCode = process.waitFor()
    check(exitCode == 0) { "cp -a failed copying cef_server.app with exit code $exitCode" }
  }

  private fun copyDirectorySubset(
    sourceDir: File,
    targetDir: File,
    exactNames: Set<String>,
  ) {
    require(sourceDir.isDirectory) { "Expected JBR native directory at ${sourceDir.absolutePath}" }
    targetDir.mkdirs()
    sourceDir.listFiles().orEmpty().forEach { entry ->
      val shouldCopy = when {
        entry.isDirectory -> entry.name == "locales"
        entry.name in exactNames -> true
        entry.extension == "pak" || entry.extension == "bin" -> true
        else -> false
      }
      if (shouldCopy) {
        val destination = File(targetDir, entry.name)
        if (entry.isDirectory) {
          entry.copyRecursively(destination, overwrite = true)
        } else {
          entry.copyTo(destination, overwrite = true)
          if (entry.canExecute()) {
            destination.setExecutable(true, false)
          }
        }
      }
    }
  }
}

class CopyJcefRuntimeFilesAction(
  private val jbrRoot: File,
  private val runtimeDir: DirectoryProperty,
  private val platform: JbrPlatform,
) : Action<Task> {
  override fun execute(task: Task) {
    JbrNativeFiles.copyIntoRuntime(jbrRoot, runtimeDir.get().asFile, platform)
  }
}

class CopyMacJcefFrameworksAction(
  private val jbrRoot: File,
  private val distributableDir: DirectoryProperty,
  private val appName: String,
) : Action<Task> {
  override fun execute(task: Task) {
    val appBundle = File(distributableDir.get().asFile, "$appName.app")
    check(appBundle.isDirectory) { "Expected macOS app bundle at ${appBundle.absolutePath}" }
    JbrNativeFiles.copyMacFrameworksIntoApp(jbrRoot, appBundle)
  }
}
