import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import java.io.File
import java.util.zip.ZipFile
import javax.inject.Inject

private const val INSTALLER_TEMPLATE = "main.wxs"
private const val INSTALLER_TEMPLATE_IN_JMOD = "classes/jdk/jpackage/internal/resources/$INSTALLER_TEMPLATE"
private const val COMPOSE_FILE_ASSOCIATIONS_INPUT = "fileAssociations\$compose"
private val mediaElement = Regex("<Media\\s[^>]*>")

internal fun withLzxCabinet(template: String): String {
  val media = mediaElement.findAll(template).singleOrNull()?.value
  check(media != null && "CompressionLevel" !in media) {
    "Expected jpackage's $INSTALLER_TEMPLATE to have one <Media> element that sets no CompressionLevel. " +
      "The JDK changed it: check how its installer is compressed now."
  }
  return template.replace(media, media.replaceFirst("<Media", "<Media CompressionLevel=\"high\""))
}

internal fun readInstallerTemplate(jpackageJmod: File): String =
  ZipFile(jpackageJmod).use { jmod ->
    val template = checkNotNull(jmod.getEntry(INSTALLER_TEMPLATE_IN_JMOD)) {
      "$INSTALLER_TEMPLATE_IN_JMOD is missing from $jpackageJmod. Only a Windows JDK has it."
    }
    jmod.getInputStream(template).bufferedReader().readText()
  }

internal fun onlyMsiIn(dir: File): File {
  val files = dir.listFiles().orEmpty().sorted()
  return checkNotNull(files.singleOrNull { it.extension == "msi" }) {
    "Expected jpackage to leave exactly one .msi in $dir, found: ${files.joinToString { it.name }.ifEmpty { "no files" }}"
  }
}

@DisableCachingByDefault(because = "The installer is large and only packaging builds make it")
abstract class PackageLzxMsiTask @Inject constructor(
  private val execOperations: ExecOperations,
  private val fileOperations: FileSystemOperations,
) : DefaultTask() {
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val jpackage: RegularFileProperty

  @get:InputFile
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val jpackageJmod: RegularFileProperty

  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val wixToolset: DirectoryProperty

  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val appImage: DirectoryProperty

  @get:Input
  abstract val installerOptions: ListProperty<String>

  @get:OutputDirectory
  abstract val destinationDir: DirectoryProperty

  @TaskAction
  fun run() {
    fileOperations.delete { delete(destinationDir) }
    packMsi()
    checkMsi(onlyMsiIn(destinationDir.get().asFile))
  }

  private fun packMsi() {
    val resourceDir = File(temporaryDir, "resources").apply { mkdirs() }
    File(resourceDir, INSTALLER_TEMPLATE).writeText(withLzxCabinet(readInstallerTemplate(jpackageJmod.get().asFile)))
    execOperations.exec {
      executable(jpackage.get().asFile)
      args("--type", "msi")
      args("--app-image", appImage.get().asFile)
      args("--resource-dir", resourceDir)
      args("--dest", destinationDir.get().asFile)
      args(installerOptions.get())
      environment("PATH", listOf(wixToolset.get().asFile.path, System.getenv("PATH")).joinToString(File.pathSeparator))
    }
  }

  private fun checkMsi(msi: File) {
    val unpackedDir = File(temporaryDir, "unpacked")
    fileOperations.delete { delete(unpackedDir) }
    unpackedDir.mkdirs()
    execOperations.exec {
      executable("msiexec")
      args("/a", msi, "/qn", "TARGETDIR=$unpackedDir")
    }
    val packedApp = appImage.get().asFile
    checkMsiUnpacksToApp(packedApp, File(unpackedDir, packedApp.name))
    fileOperations.delete { delete(unpackedDir) }
  }
}

fun Project.registerPackageReleaseLzxMsi(jbr: JbrLayout): TaskProvider<PackageLzxMsiTask> {
  val packageReleaseMsi = tasks.named<AbstractJPackageTask>("packageReleaseMsi")
  return tasks.register<PackageLzxMsiTask>("packageReleaseLzxMsi") {
    val composeMsi = packageReleaseMsi.get()
    composeMsi.requireNoFileAssociations()
    group = composeMsi.group
    description = "Packs the release app into an .msi whose cabinet uses LZX compression."
    dependsOn(composeMsi.taskDependencies)
    jpackage.set(File(jbr.javaHome, "bin/jpackage.exe"))
    jpackageJmod.set(File(jbr.javaHome, "jmods/jdk.jpackage.jmod"))
    wixToolset.set(composeMsi.wixToolsetDir)
    appImage.set(composeMsi.appImage.dir(composeMsi.packageName))
    installerOptions.set(composeMsi.windowsInstallerOptions())
    destinationDir.set(layout.buildDirectory.dir("compose/binaries/main-release/lzx-msi"))
  }
}

private fun AbstractJPackageTask.requireNoFileAssociations() {
  check(inputs.properties.getValue(COMPOSE_FILE_ASSOCIATIONS_INPUT) == emptySet<Any>()) {
    "packageReleaseLzxMsi can't pass file associations on to jpackage, so the .msi would lack them. " +
      "Teach it to before adding a fileAssociation to nativeDistributions."
  }
}

private fun AbstractJPackageTask.windowsInstallerOptions(): List<String> {
  val values = listOf(
    "--name" to packageName,
    "--app-version" to packageVersion,
    "--description" to packageDescription,
    "--copyright" to packageCopyright,
    "--vendor" to packageVendor,
    "--license-file" to licenseFile.map { it.asFile.path },
    "--install-dir" to installationPath,
    "--win-menu-group" to winMenuGroup,
    "--win-upgrade-uuid" to winUpgradeUuid,
  ).flatMap { (option, value) -> value.orNull?.let { listOf(option, it) }.orEmpty() }
  val switches = listOf(
    "--win-dir-chooser" to winDirChooser,
    "--win-menu" to winMenu,
    "--win-per-user-install" to winPerUserInstall,
    "--win-shortcut" to winShortcut,
  ).filter { (_, enabled) -> enabled.getOrElse(false) }.map { (option, _) -> option }
  return values + switches + freeArgs.getOrElse(emptyList())
}
