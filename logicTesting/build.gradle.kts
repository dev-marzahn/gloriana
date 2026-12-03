plugins {
  id("gloriana.kotlin-jvm")
  id("gloriana.detekt")
}

dependencies {
  api(projects.sharedLogic)
  implementation(libs.kotlinx.coroutines.core)
}
