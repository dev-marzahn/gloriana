plugins {
  id("gloriana.kotlin-jvm")
  id("gloriana.detekt")
  id("gloriana.pitest")
}

dependencies {
  api(projects.sharedLogic)
  api(platform(libs.junit.bom))
  api(libs.kotlin.test.junit5)
  implementation(libs.kotlinx.coroutines.core)
}
