import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask

plugins {
  id("gloriana.kotlin-jvm")
  id("gloriana.compose")
  id("gloriana.detekt")
  id("gloriana.no-http-logging")
  id("gloriana.jcef")
  id("gloriana.pitest")
}

private val jbr = extensions.getByType(typeOf<Provider<JbrLayout>>()).get()

dependencies {
  implementation(projects.sharedUI)
  implementation(compose.desktop.currentOs)
  implementation(libs.compose.components.resources)
  implementation(libs.kotlinx.coroutines.swing)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.java.keyring)
  implementation(libs.jna)
  testImplementation(projects.logicTesting)
  testImplementation(libs.koin.test)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.compose.ui.test)
  testImplementation(libs.jetbrains.lifecycle.viewmodel.savedstate)
}

compose.desktop {
  application {
    mainClass = "dev.marzahn.gloriana.desktop.MainKt"
    javaHome = jbr.javaHome.absolutePath
    jvmArgs.addAll(JbrProvisioner.JcefJvmArgs)
    buildTypes.release.proguard.configurationFiles.from(layout.projectDirectory.file("proguard-rules.pro"))
    nativeDistributions {
      targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
      packageName = "Gloriana"
      packageVersion = appVersion.toString()
      description = "Local-first roleplay chats with AI characters"
      vendor = "Leon Marzahn"
      copyright = "Copyright (C) 2026 Leon Marzahn"
      modules(
        "java.instrument",
        "java.logging",
        "java.management",
        "java.naming",
        "java.net.http",
        "java.prefs",
        "java.sql",
        "java.xml",
        "jdk.crypto.ec",
        "jdk.unsupported",
        "jcef",
      )
      macOS {
        bundleID = "dev.marzahn.gloriana"
        appCategory = "public.app-category.utilities"
        iconFile.set(layout.projectDirectory.file("packaging/icon.icns"))
      }
      windows {
        upgradeUuid = "b53d3227-85f3-4b4a-9c02-0b12566fb86b"
        menuGroup = "Gloriana"
        iconFile.set(layout.projectDirectory.file("packaging/icon.ico"))
      }
      linux {
        debMaintainer = "leon@marzahn.co.uk"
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

tasks.withType<AbstractJLinkTask>().configureEach {
  doLast(CopyJcefRuntimeFilesAction(jbr.rootDir, destinationDir, jbr.platform))
}

tasks.withType<AbstractJPackageTask>()
  .named { it == "createDistributable" || it == "createReleaseDistributable" }
  .configureEach {
    if (jbr.platform.isMac) {
      doLast(CopyMacJcefFrameworksAction(jbr.rootDir, destinationDir, "Gloriana"))
    }
  }

tasks.withType<JavaExec>().named { it == "run" }.configureEach {
  systemProperty("gloriana.debuggable", "true")
}
