plugins {
  `kotlin-dsl`
}

fun pluginArtifact(plugin: Provider<PluginDependency>) =
  plugin.map { "${it.pluginId}:${it.pluginId}.gradle.plugin:${it.version.requiredVersion}" }

val pitestFilterJar = configurations.create("pitestFilterJar") {
  isCanBeConsumed = false
  isCanBeResolved = true
}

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
  implementation(pluginArtifact(libs.plugins.pitest))
  pitestFilterJar(project(path = ":pitest-filter", configuration = "pitestFilterJar"))

  testImplementation(gradleTestKit())
  testImplementation(libs.kotlin.test)
  testImplementation(platform(libs.junit.bom))
  testRuntimeOnly(libs.junit.platform.launcher)
}

val writePitestFilterJarPath = tasks.register("writePitestFilterJarPath") {
  val jarFiles = pitestFilterJar
  val outputDir = layout.buildDirectory.dir("generated/pitest-filter")
  inputs.files(jarFiles).withPathSensitivity(PathSensitivity.ABSOLUTE)
  outputs.dir(outputDir)
  doLast {
    val jar = jarFiles.singleFile
    val outFile = outputDir.get().file("META-INF/gloriana-pitest-filter.path").asFile
    outFile.parentFile.mkdirs()
    outFile.writeText(jar.absolutePath)
  }
}

sourceSets.main {
  resources.srcDir(writePitestFilterJarPath)
}

val heavyTestsSource = layout.projectDirectory.file("../logicTesting/src/main/kotlin/dev/marzahn/gloriana/logic/testing/HeavyTests.kt").asFile
val rootLocalProperties = layout.projectDirectory.file("../local.properties").asFile

val buildSlotTestForks = providers.environmentVariable("BUILD_SLOT_CPUS")
  .map { raw ->
    val cpus = raw.trim().toIntOrNull()
    require(cpus != null && cpus > 0) { "BUILD_SLOT_CPUS must be a positive integer, got '$raw'" }
    (cpus + 1) / 2
  }
  .orElse(1)

tasks.test {
  useJUnitPlatform()
  maxHeapSize = libs.versions.test.max.heap.get()
  maxParallelForks = buildSlotTestForks.get()
  inputs.file(heavyTestsSource).withPropertyName("heavyTestsSource").withPathSensitivity(PathSensitivity.RELATIVE)
  systemProperty("test.kotlin.version", libs.versions.kotlin.get())
  systemProperty("test.kotlinx.serialization.version", libs.versions.kotlinx.serialization.get())
  systemProperty("test.junit.version", libs.versions.junit.get())
  systemProperty("test.pitest.version", libs.versions.pitest.asProvider().get())
  systemProperty("test.pitest.junit5.version", libs.versions.pitest.junit5.get())
  systemProperty("test.max.heap", libs.versions.test.max.heap.get())
  systemProperty("test.android.compile.sdk", libs.versions.android.compileSdk.get())
  systemProperty("test.android.min.sdk", libs.versions.android.minSdk.get())
  systemProperty("test.android.target.sdk", libs.versions.android.targetSdk.get())
  systemProperty("test.heavy.tests.source", heavyTestsSource.absolutePath)
  if (rootLocalProperties.isFile) {
    systemProperty("test.local.properties", rootLocalProperties.absolutePath)
  }
}

tasks.check {
  dependsOn(":pitest-filter:check")
}
