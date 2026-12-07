import org.jetbrains.compose.desktop.application.dsl.TargetFormat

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

compose.desktop {
  application {
    mainClass = "dev.marzahn.gloriana.desktop.MainKt"
    buildTypes.release.proguard.configurationFiles.from(layout.projectDirectory.file("proguard-rules.pro"))
    nativeDistributions {
      targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
      packageName = "Gloriana"
      packageVersion = appVersion.toString()
      description = "Local-first roleplay chats with AI characters"
      vendor = "Leon Marzahn"
      copyright = "Copyright (C) 2026 Leon Marzahn"
      macOS {
        bundleID = "dev.marzahn.gloriana"
        appCategory = "public.app-category.utilities"
        packageVersion = appVersion.macPackageVersion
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

tasks.withType<JavaExec>().named { it == "run" }.configureEach {
  systemProperty("gloriana.debuggable", "true")
}
