plugins {
  id("conventions.kotlin-jvm")
  id("gloriana.test-jvm")
}

dependencies {
  compileOnly(conventions.detekt.api)
  testImplementation(conventions.detekt.api)
  testImplementation(conventions.detekt.test)
  detektPlugins(conventions.compose.rules.detekt)
}
