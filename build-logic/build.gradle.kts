plugins {
  `kotlin-dsl`
}

fun pluginArtifact(plugin: Provider<PluginDependency>) =
  plugin.map { "${it.pluginId}:${it.pluginId}.gradle.plugin:${it.version.requiredVersion}" }

val sharedPlugins = configurations.create("sharedPlugins") {
  isCanBeConsumed = false
  isCanBeResolved = true
}

val tierFixtures = sourceSets.create("tierFixtures")

dependencies {
  tierFixtures.implementationConfigurationName(platform(conventions.junit.bom))
  tierFixtures.implementationConfigurationName(kotlin("test-junit5"))
  tierFixtures.implementationConfigurationName(conventions.compose.ui.test)

  implementation(pluginArtifact(conventions.plugins.kotlin.multiplatform))
  implementation(pluginArtifact(conventions.plugins.kotlin.compose))
  implementation(pluginArtifact(conventions.plugins.kotlin.allopen))
  implementation(pluginArtifact(conventions.plugins.android.application))
  implementation(pluginArtifact(conventions.plugins.compose.multiplatform))
  implementation(pluginArtifact(conventions.plugins.koin.compiler))
  implementation(pluginArtifact(conventions.plugins.detekt))
  implementation(pluginArtifact(libs.plugins.kotlinx.benchmark))
  implementation(pluginArtifact(libs.plugins.ksp))
  implementation(pluginArtifact(libs.plugins.room))
  implementation(libs.asm.tree)
  compileOnly(conventions.shared.plugins)

  testImplementation(gradleTestKit())
  testImplementation(conventions.shared.plugins)
  sharedPlugins(conventions.shared.plugins)
  testImplementation(conventions.kotlin.test)
  testImplementation(platform(conventions.junit.bom))
  testRuntimeOnly(conventions.junit.platform.launcher)
  testRuntimeOnly(tierFixtures.output)
}

val heavyTestsSource = layout.projectDirectory.file("../logicTesting/src/main/kotlin/dev/marzahn/gloriana/logic/testing/HeavyTests.kt").asFile
val buildLogicBuildScript = layout.projectDirectory.file("build.gradle.kts").asFile
val elizabethScript = layout.projectDirectory.file("elizabeth.sh").asFile
val elizabethFiles = layout.projectDirectory.file("elizabeth.files").asFile

val buildSlotDefaultCpus = 2
val buildSlotTestForks = providers.environmentVariable("BUILD_SLOT_CPUS")
  .map { raw ->
    val cpus = raw.trim().toIntOrNull()
    require(cpus != null && cpus > 0) { "BUILD_SLOT_CPUS must be a positive integer, got '$raw'" }
    cpus
  }
  .orElse(buildSlotDefaultCpus)
  .map { cpus -> (cpus + 1) / 2 }

tasks.pluginUnderTestMetadata {
  pluginClasspath.from(sharedPlugins)
}

tasks.test {
  useJUnitPlatform()
  maxHeapSize = libs.versions.test.max.heap.get()
  maxParallelForks = buildSlotTestForks.get()
  inputs.file(heavyTestsSource).withPropertyName("heavyTestsSource").withPathSensitivity(PathSensitivity.RELATIVE)
  inputs.file(buildLogicBuildScript).withPropertyName("buildLogicBuildScript").withPathSensitivity(PathSensitivity.RELATIVE)
  systemProperty("test.max.heap", libs.versions.test.max.heap.get())
  systemProperty("test.androidx.test.orchestrator", libs.versions.androidx.test.orchestrator.get())
  systemProperty("test.androidx.test.services", libs.versions.androidx.test.services.get())
  systemProperty("test.local.properties", layout.projectDirectory.file("../local.properties").asFile.absolutePath)
  systemProperty("test.heavy.tests.source", heavyTestsSource.absolutePath)
  systemProperty("test.build.logic.script", buildLogicBuildScript.absolutePath)
  inputs.files(elizabethScript, elizabethFiles).withPropertyName("elizabethScript").withPathSensitivity(PathSensitivity.RELATIVE)
  systemProperty("test.elizabeth.script", elizabethScript.absolutePath)
}
