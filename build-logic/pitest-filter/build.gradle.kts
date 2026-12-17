plugins {
  kotlin("jvm")
}

dependencies {
  compileOnly(libs.pitest.entry)

  testImplementation(libs.kotlin.test)
  testImplementation(libs.pitest.entry)
  testImplementation(platform(libs.junit.bom))
  testRuntimeOnly(libs.junit.platform.launcher)
}

val pitestFilterJar = configurations.create("pitestFilterJar") {
  isCanBeConsumed = true
  isCanBeResolved = false
}

artifacts {
  add(pitestFilterJar.name, tasks.jar)
}

tasks.test {
  useJUnitPlatform()
  maxHeapSize = libs.versions.test.max.heap.get()
}
