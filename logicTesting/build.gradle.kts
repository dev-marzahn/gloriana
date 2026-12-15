plugins {
  id("gloriana.kotlin-jvm")
  id("gloriana.detekt")
  id("gloriana.pitest")
}

dependencies {
  api(projects.sharedLogic)
  implementation(libs.kotlinx.coroutines.core)
}
