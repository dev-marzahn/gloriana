plugins {
  id("conventions.kotlin-jvm")
  id("gloriana.detekt")
  id("gloriana.test-jvm")
}

dependencies {
  api(projects.sharedLogic)
  api(platform(conventions.junit.bom))
  api(conventions.kotlin.test.junit5)
  implementation(conventions.kotlinx.coroutines.core)
}
