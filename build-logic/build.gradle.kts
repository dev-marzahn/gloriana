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

tasks.test {
  useJUnitPlatform()
  maxHeapSize = libs.versions.test.max.heap.get()
  systemProperty("test.kotlin.version", libs.versions.kotlin.get())
  systemProperty("test.kotlinx.serialization.version", libs.versions.kotlinx.serialization.get())
  systemProperty("test.junit.version", libs.versions.junit.get())
  systemProperty("test.pitest.version", libs.versions.pitest.asProvider().get())
  systemProperty("test.pitest.junit5.version", libs.versions.pitest.junit5.get())
  systemProperty("test.max.heap", libs.versions.test.max.heap.get())
}

tasks.check {
  dependsOn(":pitest-filter:check")
}
