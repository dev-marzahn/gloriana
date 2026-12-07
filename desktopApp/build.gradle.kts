import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractProguardTask
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
  id("gloriana.kotlin-jvm")
  id("gloriana.compose")
  id("gloriana.detekt")
  id("gloriana.no-http-logging")
}

dependencies {
  implementation(projects.sharedUI)
  implementation(compose.desktop.currentOs)
  implementation(libs.compose.components.resources)
  implementation(libs.kotlinx.coroutines.swing)
  implementation(libs.java.keyring)
  implementation(libs.jna)
  testImplementation(libs.koin.test)
  testImplementation(libs.jetbrains.lifecycle.viewmodel.savedstate)
}

val desktopVersion = appVersion
val macPackageVersion = if (desktopVersion.major == 0) {
  "1.${desktopVersion.minor}.${desktopVersion.patch}"
} else {
  desktopVersion.toString()
}

compose.desktop {
  application {
    mainClass = "dev.marzahn.gloriana.desktop.MainKt"
    buildTypes.release.proguard.configurationFiles.from(layout.projectDirectory.file("proguard-rules.pro"))
    nativeDistributions {
      targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
      packageName = "Gloriana"
      packageVersion = desktopVersion.toString()
      description = "Local-first roleplay chats with AI characters"
      vendor = "Leon Marzahn"
      copyright = "Copyright (C) 2026 Leon Marzahn"
      macOS {
        bundleID = "dev.marzahn.gloriana"
        appCategory = "public.app-category.utilities"
        packageVersion = macPackageVersion
        iconFile.set(layout.projectDirectory.file("packaging/icon.icns"))
      }
      windows {
        upgradeUuid = "b53d3227-85f3-4b4a-9c02-0b12566fb86b"
        menuGroup = "Gloriana"
        perUserInstall = true
        iconFile.set(layout.projectDirectory.file("packaging/icon.ico"))
      }
      linux {
        debMaintainer = "Leon Marzahn"
        menuGroup = "Utility"
        appCategory = "Utility"
        iconFile.set(layout.projectDirectory.file("packaging/icon.png"))
      }
    }
  }
}

compose.resources {
  generateResClass = never
}

tasks.withType<JavaExec>().named { it == "run" }.configureEach {
  systemProperty("gloriana.debuggable", "true")
}

class StripJarSignatures(private val outputDir: DirectoryProperty) : Action<Task> {
  override fun execute(task: Task) {
    outputDir.get().asFile.walkTopDown()
      .filter { it.isFile && it.extension == "jar" }
      .forEach(::strip)
  }

  private fun isSignatureEntry(name: String): Boolean {
    if (!name.startsWith("META-INF/")) return false
    val leaf = name.removePrefix("META-INF/")
    return '/' !in leaf && signatureExtensions.any { leaf.endsWith(it, ignoreCase = true) }
  }

  private fun strip(jar: File) {
    val hasSignature = ZipFile(jar).use { zip ->
      zip.entries().asSequence().any { isSignatureEntry(it.name) }
    }
    if (!hasSignature) return
    val rewritten = File(jar.parentFile, "${jar.name}.unsigned")
    ZipFile(jar).use { input ->
      ZipOutputStream(rewritten.outputStream().buffered()).use { output ->
        for (entry in input.entries()) {
          if (isSignatureEntry(entry.name)) continue
          output.putNextEntry(ZipEntry(entry.name).apply { time = entry.time })
          if (!entry.isDirectory) input.getInputStream(entry).use { it.copyTo(output) }
          output.closeEntry()
        }
      }
    }
    Files.move(rewritten.toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING)
  }

  private companion object {
    val signatureExtensions = listOf(".SF", ".DSA", ".RSA", ".EC")
  }
}

tasks.withType<AbstractProguardTask>().configureEach {
  doLast(StripJarSignatures(destinationDir))
}
