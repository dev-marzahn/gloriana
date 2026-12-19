plugins {
  `kotlin-dsl`
}

fun pluginArtifact(plugin: Provider<PluginDependency>) =
  plugin.map { "${it.pluginId}:${it.pluginId}.gradle.plugin:${it.version.requiredVersion}" }

dependencies {
  implementation(pluginArtifact(libs.plugins.kotlin.jvm))
  implementation(pluginArtifact(libs.plugins.kotlin.multiplatform))
  implementation(pluginArtifact(libs.plugins.kotlin.compose))
  implementation(pluginArtifact(libs.plugins.kotlin.serialization))
  implementation(pluginArtifact(libs.plugins.kotlin.allopen))
  implementation(pluginArtifact(libs.plugins.kotlinx.benchmark))
  implementation(pluginArtifact(libs.plugins.android.application))
  implementation(pluginArtifact(libs.plugins.android.kotlin.multiplatform.library))
  implementation(pluginArtifact(libs.plugins.compose.multiplatform))
  implementation(pluginArtifact(libs.plugins.koin.compiler))
  implementation(pluginArtifact(libs.plugins.ksp))
  implementation(pluginArtifact(libs.plugins.room))
  implementation(pluginArtifact(libs.plugins.detekt))

  testImplementation(gradleTestKit())
  testImplementation(libs.kotlin.test)
  testImplementation(platform(libs.junit.bom))
  testRuntimeOnly(libs.junit.platform.launcher)
}

val heavyTestsSource = layout.projectDirectory.file("../logicTesting/src/main/kotlin/dev/marzahn/gloriana/logic/testing/HeavyTests.kt").asFile
val rootLocalProperties = layout.projectDirectory.file("../local.properties").asFile
val buildLogicBuildScript = layout.projectDirectory.file("build.gradle.kts").asFile
val elizabethScript = layout.projectDirectory.file("elizabeth.sh").asFile

val buildSlotDefaultCpus = 2
val buildSlotTestForks = providers.environmentVariable("BUILD_SLOT_CPUS")
  .map { raw ->
    val cpus = raw.trim().toIntOrNull()
    require(cpus != null && cpus > 0) { "BUILD_SLOT_CPUS must be a positive integer, got '$raw'" }
    cpus
  }
  .orElse(buildSlotDefaultCpus)
  .map { cpus -> (cpus + 1) / 2 }

tasks.test {
  useJUnitPlatform()
  maxHeapSize = libs.versions.test.max.heap.get()
  maxParallelForks = buildSlotTestForks.get()
  inputs.file(heavyTestsSource).withPropertyName("heavyTestsSource").withPathSensitivity(PathSensitivity.RELATIVE)
  inputs.file(buildLogicBuildScript).withPropertyName("buildLogicBuildScript").withPathSensitivity(PathSensitivity.RELATIVE)
  systemProperty("test.kotlin.version", libs.versions.kotlin.get())
  systemProperty("test.junit.version", libs.versions.junit.get())
  systemProperty("test.max.heap", libs.versions.test.max.heap.get())
  systemProperty("test.android.compile.sdk", libs.versions.android.compileSdk.get())
  systemProperty("test.android.min.sdk", libs.versions.android.minSdk.get())
  systemProperty("test.android.target.sdk", libs.versions.android.targetSdk.get())
  systemProperty("test.androidx.test.orchestrator", libs.versions.androidx.test.orchestrator.get())
  systemProperty("test.androidx.test.services", libs.versions.androidx.test.services.get())
  systemProperty("test.heavy.tests.source", heavyTestsSource.absolutePath)
  systemProperty("test.build.logic.script", buildLogicBuildScript.absolutePath)
  inputs.file(elizabethScript).withPropertyName("elizabethScript").withPathSensitivity(PathSensitivity.RELATIVE)
  systemProperty("test.elizabeth.script", elizabethScript.absolutePath)
  if (rootLocalProperties.isFile) {
    systemProperty("test.local.properties", rootLocalProperties.absolutePath)
  }
}
