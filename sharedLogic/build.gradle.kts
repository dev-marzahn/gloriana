import java.io.ByteArrayOutputStream
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

plugins {
  id("conventions.kmp-library")
  alias(conventions.plugins.kotlin.serialization)
  id("gloriana.device-tests")
  id("gloriana.detekt")
  id("gloriana.test-jvm")
  id("gloriana.room")
  id("gloriana.benchmark")
}

@CacheableTask
abstract class GenerateImportSearchFixturesTask : DefaultTask() {
  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val toolsDir: DirectoryProperty

  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val committedFixturesDir: DirectoryProperty

  @get:OutputDirectory
  abstract val outputDir: DirectoryProperty

  @get:Inject
  abstract val execOperations: ExecOperations

  @TaskAction
  fun generate() {
    val script = toolsDir.file("generate.mjs").get().asFile
    val out = outputDir.get().asFile
    val output = ByteArrayOutputStream()
    val result = try {
      execOperations.exec {
        commandLine("node", script.absolutePath, "--out", out.absolutePath)
        standardOutput = output
        errorOutput = output
        isIgnoreExitValue = true
      }
    } catch (e: Exception) {
      throw GradleException(
        "Failed to launch `node` to generate import/search test fixtures. " +
          "Install Node.js and ensure `node` is on PATH (see CONTRIBUTING.md).",
        e,
      )
    }
    if (result.exitValue != 0) {
      throw GradleException(
        "Import/search fixture generator failed (exit ${result.exitValue}):\n${output.toString(Charsets.UTF_8)}",
      )
    }
  }
}

val projectSources = isolated.rootProject.projectDirectory.asFileTree.matching {
  include("**/src/*/kotlin/**/*.kt")
  exclude("**/build/**")
}

val roomSchemas = layout.projectDirectory.dir("schemas").asFile
val importSearchFixtureToolsDir = isolated.rootProject.projectDirectory.dir("tools/import-search-fixtures")
val importSearchFixtureTools = importSearchFixtureToolsDir.asFile
val committedImportSearchFixturesDir = layout.projectDirectory.dir("src/jvmTest/resources/importSearchFixtures")
val generatedImportSearchFixturesDir = layout.buildDirectory.dir("generated/importSearchFixtures")

val generateImportSearchFixtures = tasks.register<GenerateImportSearchFixturesTask>("generateImportSearchFixtures") {
  toolsDir.set(importSearchFixtureToolsDir)
  committedFixturesDir.set(committedImportSearchFixturesDir)
  outputDir.set(generatedImportSearchFixturesDir)
}

tasks.withType<Test>().matching { it.name != "archTest" }.configureEach {
  inputs.dir(roomSchemas)
    .withPropertyName("roomSchemas").withPathSensitivity(PathSensitivity.RELATIVE)
  systemProperty("gloriana.roomSchemas", roomSchemas.relativeTo(workingDir).path)
  inputs.dir(importSearchFixtureTools)
    .withPropertyName("importSearchFixtureTools").withPathSensitivity(PathSensitivity.RELATIVE)
  systemProperty("gloriana.importSearchFixtureTools", importSearchFixtureTools.relativeTo(workingDir).path)
  inputs.dir(generateImportSearchFixtures.flatMap { it.outputDir })
    .withPropertyName("importSearchFixtureBundle").withPathSensitivity(PathSensitivity.RELATIVE)
  systemProperty(
    "gloriana.importSearchFixtureBundle",
    generatedImportSearchFixturesDir.get().asFile.relativeTo(workingDir).path,
  )
  exclude("dev/marzahn/gloriana/logic/architecture/**")
}

val jvmTestCompilation = kotlin.jvm().compilations.named("test")

val archTest = tasks.register<Test>("archTest") {
  group = "verification"
  description = "Runs Konsist architecture rules across all project sources."
  testClassesDirs = files(jvmTestCompilation.map { it.output.classesDirs })
  classpath = files(
    jvmTestCompilation.map { it.output.allOutputs },
    jvmTestCompilation.map { it.runtimeDependencyFiles },
  )
  include("dev/marzahn/gloriana/logic/architecture/**")
  inputs.files(projectSources)
    .withPropertyName("projectSources").withPathSensitivity(PathSensitivity.RELATIVE)
    .ignoreEmptyDirectories()
}

tasks.named("check") {
  dependsOn(archTest)
}

tasks.named("fastCheck") {
  dependsOn(archTest)
}

kotlin {
  android {
    namespace = "dev.marzahn.gloriana.logic"
  }

  sourceSets {
    commonMain.dependencies {
      api(libs.androidx.paging.common)
      api(conventions.koin.core)
      implementation(conventions.kotlinx.coroutines.core)
      implementation(conventions.kotlinx.serialization.json)
      implementation(conventions.ktor.client.core)
      implementation(conventions.ktor.client.content.negotiation)
      implementation(conventions.ktor.serialization.kotlinx.json)
      implementation(libs.quickjs.kt)
    }
    getByName("jvmSharedMain").dependencies {
      implementation(conventions.ktor.client.okhttp)
      implementation(libs.bouncycastle.prov)
      implementation(libs.jtokkit)
    }
    androidMain.dependencies {
      implementation(conventions.tink.android)
    }
    jvmMain.dependencies {
      implementation(conventions.tink)
    }
    jvmTest.dependencies {
      implementation(libs.androidx.paging.testing)
      implementation(conventions.kotlinx.coroutines.test)
      implementation(libs.konsist)
      implementation(libs.kotest.property)
      implementation(libs.androidx.room.testing)
      implementation(project(":stubHost"))
      implementation(projects.logicTesting)
    }
    getByName("androidDeviceTest").dependencies {
      implementation(conventions.kotlin.test)
      implementation(conventions.androidx.test.runner)
      implementation(conventions.androidx.test.ext.junit)
      implementation(libs.androidx.room.testing)
    }
  }
}
